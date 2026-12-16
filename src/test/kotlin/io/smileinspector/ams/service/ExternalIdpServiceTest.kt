package io.smileinspector.ams.service

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.smileinspector.ams.auth.context.UserSecurityContext
import io.smileinspector.ams.dto.ExternalIdpRequestDto
import io.smileinspector.ams.entity.ExternalIdpProvider
import io.smileinspector.ams.entity.IdpConfig
import io.smileinspector.ams.repository.AccountKeyConfigRepository
import io.smileinspector.ams.repository.IdpConfigRepository
import software.amazon.awssdk.services.cognitoidentityprovider.model.CreateIdentityProviderResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.CreateUserPoolClientResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.DescribeIdentityProviderResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.DescribeUserPoolClientResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.IdentityProviderType
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserPoolClientType
import java.util.UUID

private val ACCOUNT_UID: UUID = UUID.fromString("00000000-0000-0000-0000-000000000123")
private const val COGNITO_CLIENT_ID = "created-cognito-client-id"

private val REQUEST = ExternalIdpRequestDto(
    issuerUrl = "https://issuer.example.com",
    authorizeUrl = "https://issuer.example.com/authorize",
    tokenUrl = "https://issuer.example.com/token",
    jwksUri = "https://issuer.example.com/.well-known/jwks.json",
    clientId = "oidc-client-id",
    clientSecret = "oidc-secret",
    callbackUrls = listOf("https://app.example.com/callback"),
    logoutUrls = listOf("https://app.example.com/logout"),
    scopes = listOf("openid", "email", "profile"),
)

private class Fixture(keycloakEnabled: Boolean, defaultProvider: String = "KEYCLOAK", root: Boolean = true) {
    val cognito = mockk<CognitoIdpService>()
    val keycloak = mockk<KeycloakExternalIdpService>(relaxUnitFun = true) {
        every { enabled } returns keycloakEnabled
    }
    val security = mockk<UserSecurityContext> {
        every { hasRootPermission() } returns root
    }
    val repository = mockk<IdpConfigRepository>()
    val accessControl = mockk<AccessControlService> {
        coEvery { canManageExternalIdp(ACCOUNT_UID) } returns true
        coEvery { ensureAccountRegionAccessible(any()) } returns Unit
    }
    val accountKeys = mockk<AccountKeyConfigRepository> {
        coEvery { existsForAccount(any()) } returns true
    }
    val saved = slot<IdpConfig>()
    val providerName = ExternalIdpService.createProviderName(ACCOUNT_UID)
    val embedClientId = KeycloakExternalIdpService.embedClientId(ACCOUNT_UID)

    val service = ExternalIdpService(
        cognitoIdpService = cognito,
        keycloakExternalIdpService = keycloak,
        userSecurityContext = security,
        idpConfigRepository = repository,
        accessControlService = accessControl,
        accountKeyConfigRepository = accountKeys,
        alternateViewerUrlAccountUidsRaw = "",
        defaultProviderRaw = defaultProvider,
    )

    init {
        coEvery { repository.findByAccountUid(ACCOUNT_UID) } returns null
        coEvery { repository.save(capture(saved)) } answers { firstArg() }
        coEvery { cognito.createIdentityProvider(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns
            mockk<CreateIdentityProviderResponse>()
        val userPoolClient = mockk<UserPoolClientType> { every { clientId() } returns COGNITO_CLIENT_ID }
        coEvery { cognito.createUserPoolClient(any(), any(), any(), any(), any(), any(), any()) } returns
            mockk<CreateUserPoolClientResponse> { every { userPoolClient() } returns userPoolClient }
        coEvery { cognito.deleteUserPoolClient(any()) } returns Unit
        coEvery { cognito.deleteIdentityProvider(any()) } returns Unit
    }

    fun existing(config: IdpConfig) {
        coEvery { repository.findByAccountUid(ACCOUNT_UID) } returns config
    }

    fun cognitoCopy(secret: String?) {
        val details = buildMap {
            put("oidc_issuer", "https://issuer.example.com")
            put("authorize_url", "https://issuer.example.com/authorize")
            put("token_url", "https://issuer.example.com/token")
            put("jwks_uri", "https://issuer.example.com/jwks")
            put("client_id", "oidc-client-id")
            put("authorize_scopes", "openid email profile")
            secret?.let { put("client_secret", it) }
        }
        coEvery { cognito.describeIdentityProvider(providerName) } returns mockk<DescribeIdentityProviderResponse> {
            every { identityProvider() } returns IdentityProviderType.builder().providerDetails(details).build()
        }
        coEvery { cognito.describeUserPoolClient(COGNITO_CLIENT_ID) } returns mockk<DescribeUserPoolClientResponse> {
            every { userPoolClient() } returns UserPoolClientType.builder()
                .callbackURLs("https://clinic.example.com/callback")
                .logoutURLs("https://clinic.example.com/logout")
                .build()
        }
    }
}

private fun cognitoOnlyConfig() = IdpConfig.create(
    accountUid = ACCOUNT_UID,
    clientId = COGNITO_CLIENT_ID,
    redirectUri = "https://clinic.example.com/callback",
    logoutUri = "https://clinic.example.com/logout",
    viewerUrl = "",
    identityProvider = ExternalIdpService.createProviderName(ACCOUNT_UID),
)

class ExternalIdpServiceTest : StringSpec({

    "createExternalIdp should rollback created aws resources when save fails" {
        val f = Fixture(keycloakEnabled = false)
        val expectedError = RuntimeException("failed to save idp config")
        coEvery { f.repository.save(any()) } throws expectedError

        val actualError = shouldThrow<RuntimeException> {
            f.service.createExternalIdp(ACCOUNT_UID, REQUEST)
        }

        actualError shouldBe expectedError
        // We remove the created user pool client and identity provider to avoid leaving orphaned resources in AWS
        coVerify(exactly = 1) { f.cognito.deleteUserPoolClient(COGNITO_CLIENT_ID) }
        coVerify(exactly = 1) { f.cognito.deleteIdentityProvider(f.providerName) }
    }

    "without keycloak an account stays on cognito whatever the default says" {
        val f = Fixture(keycloakEnabled = false, defaultProvider = "KEYCLOAK")

        val response = f.service.createExternalIdp(ACCOUNT_UID, REQUEST)

        response.provider shouldBe "COGNITO"
        f.saved.captured.provider shouldBe "COGNITO"
        f.saved.captured.keycloakClientId shouldBe ""
        coVerify(exactly = 0) { f.keycloak.createIdentityProvider(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    "with keycloak the idp is created on both sides and the default picks the active one" {
        val f = Fixture(keycloakEnabled = true, defaultProvider = "KEYCLOAK")

        val response = f.service.createExternalIdp(ACCOUNT_UID, REQUEST)

        response.provider shouldBe "KEYCLOAK"
        f.saved.captured.provider shouldBe "KEYCLOAK"
        f.saved.captured.clientId shouldBe COGNITO_CLIENT_ID
        f.saved.captured.keycloakClientId shouldBe f.embedClientId
        coVerify(exactly = 1) {
            f.keycloak.createIdentityProvider(
                f.providerName, ACCOUNT_UID, REQUEST.issuerUrl, REQUEST.authorizeUrl, REQUEST.tokenUrl,
                REQUEST.jwksUri, REQUEST.clientId, "oidc-secret", null, REQUEST.scopes,
            )
        }
        coVerify(exactly = 1) {
            f.keycloak.createClient(f.embedClientId, f.providerName, REQUEST.callbackUrls, REQUEST.logoutUrls, null)
        }
    }

    "a keycloak failure rolls back both sides" {
        val f = Fixture(keycloakEnabled = true)
        coEvery { f.keycloak.createClient(any(), any(), any(), any(), any()) } throws RuntimeException("no flow")

        shouldThrow<RuntimeException> { f.service.createExternalIdp(ACCOUNT_UID, REQUEST) }

        coVerify(exactly = 1) { f.keycloak.deleteIdentityProvider(f.providerName) }
        coVerify(exactly = 0) { f.keycloak.deleteEmbedClient(any()) }
        coVerify(exactly = 1) { f.cognito.deleteUserPoolClient(COGNITO_CLIENT_ID) }
        coVerify(exactly = 1) { f.cognito.deleteIdentityProvider(f.providerName) }
        coVerify(exactly = 0) { f.repository.save(any()) }
    }

    "an update keeps the provider the account was switched to" {
        val f = Fixture(keycloakEnabled = true, defaultProvider = "COGNITO")
        coEvery { f.repository.findByAccountUid(ACCOUNT_UID) } returns
            cognitoOnlyConfig().also { it.provider = "KEYCLOAK"; it.keycloakClientId = f.embedClientId } andThen null
        coEvery { f.repository.delete(ACCOUNT_UID) } returns Unit

        f.service.updateExternalIdp(ACCOUNT_UID, REQUEST)

        f.saved.captured.provider shouldBe "KEYCLOAK"
        coVerify(exactly = 1) { f.keycloak.deleteEmbedClient(f.embedClientId) }
    }

    "delete removes both copies" {
        val f = Fixture(keycloakEnabled = true)
        f.existing(cognitoOnlyConfig().also { it.keycloakClientId = f.embedClientId })
        coEvery { f.repository.delete(ACCOUNT_UID) } returns Unit

        f.service.deleteExternalIdp(ACCOUNT_UID)

        coVerify(exactly = 1) { f.cognito.deleteUserPoolClient(COGNITO_CLIENT_ID) }
        coVerify(exactly = 1) { f.cognito.deleteIdentityProvider(f.providerName) }
        coVerify(exactly = 1) { f.keycloak.deleteEmbedClient(f.embedClientId) }
        coVerify(exactly = 1) { f.keycloak.deleteIdentityProvider(f.providerName) }
    }

    "switching a cognito-only account to keycloak copies its idp there, secret included" {
        val f = Fixture(keycloakEnabled = true)
        f.existing(cognitoOnlyConfig())
        f.cognitoCopy(secret = "tenant-secret")
        coEvery { f.keycloak.describeIdentityProvider(f.providerName) } returns KeycloakIdentityProvider(
            alias = f.providerName,
            issuerUrl = "https://issuer.example.com",
            authorizeUrl = "https://issuer.example.com/authorize",
            tokenUrl = "https://issuer.example.com/token",
            jwksUri = "https://issuer.example.com/jwks",
            userInfoUrl = null,
            clientId = "oidc-client-id",
            scopes = listOf("openid", "email", "profile"),
        )
        coEvery { f.keycloak.describeEmbedClient(f.embedClientId) } returns KeycloakEmbedClient(
            clientId = f.embedClientId,
            callbackUrls = listOf("https://clinic.example.com/callback"),
            logoutUrls = listOf("https://clinic.example.com/logout"),
        )

        val response = f.service.switchProvider(ACCOUNT_UID, ExternalIdpProvider.KEYCLOAK)

        response.provider shouldBe "KEYCLOAK"
        response.callbackUrls shouldBe listOf("https://clinic.example.com/callback")
        f.saved.captured.provider shouldBe "KEYCLOAK"
        f.saved.captured.keycloakClientId shouldBe f.embedClientId
        coVerify(exactly = 1) {
            f.keycloak.createIdentityProvider(
                f.providerName, ACCOUNT_UID, "https://issuer.example.com", "https://issuer.example.com/authorize",
                "https://issuer.example.com/token", "https://issuer.example.com/jwks", "oidc-client-id",
                "tenant-secret", null, listOf("openid", "email", "profile"),
            )
        }
        coVerify(exactly = 1) {
            f.keycloak.createClient(
                f.embedClientId, f.providerName, listOf("https://clinic.example.com/callback"),
                listOf("https://clinic.example.com/logout"), null,
            )
        }
    }

    "switching back to cognito only flips the field" {
        val f = Fixture(keycloakEnabled = true)
        f.existing(cognitoOnlyConfig().also { it.provider = "KEYCLOAK"; it.keycloakClientId = f.embedClientId })
        f.cognitoCopy(secret = null)
        coEvery { f.cognito.describeIdentityProvider(f.providerName) } returns mockk<DescribeIdentityProviderResponse> {
            every { identityProvider() } returns IdentityProviderType.builder().providerDetails(mapOf("client_id" to "x")).build()
        }

        val response = f.service.switchProvider(ACCOUNT_UID, ExternalIdpProvider.COGNITO)

        response.provider shouldBe "COGNITO"
        f.saved.captured.provider shouldBe "COGNITO"
        f.saved.captured.keycloakClientId shouldBe f.embedClientId
        coVerify(exactly = 0) { f.keycloak.deleteEmbedClient(any()) }
    }

    "a keycloak-only account cannot be switched to cognito" {
        val f = Fixture(keycloakEnabled = true)
        f.existing(cognitoOnlyConfig().also { it.clientId = ""; it.provider = "KEYCLOAK"; it.keycloakClientId = f.embedClientId })

        shouldThrow<IllegalArgumentException> { f.service.switchProvider(ACCOUNT_UID, ExternalIdpProvider.COGNITO) }
    }

    "only a root admin switches providers" {
        val f = Fixture(keycloakEnabled = true, root = false)

        shouldThrow<IllegalAccessException> { f.service.switchProvider(ACCOUNT_UID, ExternalIdpProvider.KEYCLOAK) }
        coVerify(exactly = 0) { f.repository.save(any()) }
    }

    "rows written before the provider field existed read as cognito" {
        IdpConfig(provider = "").activeProvider() shouldBe ExternalIdpProvider.COGNITO
        IdpConfig(provider = "keycloak").activeProvider() shouldBe ExternalIdpProvider.KEYCLOAK
    }
})
