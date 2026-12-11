package io.smileinspector.ams.controller

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.every
import io.smileinspector.ams.auth.context.UserSecurityContext
import io.smileinspector.ams.auth.permission.Permission
import io.smileinspector.ams.dto.ExternalIdpRequestDto
import io.smileinspector.ams.dto.ExternalIdpResponseDto
import io.smileinspector.ams.entity.IdpConfig
import io.smileinspector.ams.service.CognitoIdpService
import io.smileinspector.ams.repository.IdpConfigRepository
import software.amazon.awssdk.services.cognitoidentityprovider.model.CreateUserPoolClientResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.DescribeIdentityProviderResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.DescribeUserPoolClientResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.IdentityProviderType
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserPoolClientType
import java.util.UUID

@MicronautTest
class ExternalIdpControllerTest(
    @Client("/") private val client: HttpClient,
    private val userSecurityContext: UserSecurityContext,
    private val cognitoIdpService: CognitoIdpService,
    private val idpConfigRepository: IdpConfigRepository,
) : StringSpec() {

    private val testAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val testUserUid = UUID.fromString("00000000-0000-0000-0000-000000000001")

    init {
        beforeTest {
            clearAllMocks(answers = false, recordedCalls = true)
            setupDefaultMocks()
        }

        "POST /v1/external-idp should create external IdP successfully" {
            val createRequest = ExternalIdpRequestDto(
                issuerUrl = "https://issuer.example.com",
                authorizeUrl = "https://issuer.example.com/authorize",
                tokenUrl = "https://issuer.example.com/token",
                jwksUri = "https://issuer.example.com/.well-known/jwks.json",
                clientId = "test-oidc-client-id",
                callbackUrls = listOf("https://app.example.com/callback"),
                logoutUrls = listOf("https://app.example.com/logout"),
                scopes = listOf("openid", "email", "profile"),
            )

            val request = HttpRequest.POST("/v1/external-idp", createRequest)
            val response = client.toBlocking().exchange(request, ExternalIdpResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null
            response.body()!!.accountUid shouldBe testAccountUid
            response.body()!!.issuerUrl shouldBe createRequest.issuerUrl
            response.body()!!.callbackUrls shouldBe createRequest.callbackUrls
        }

        "POST /v1/external-idp should return 409 when IdP already exists" {
            val existingConfig = IdpConfig.create(
                accountUid = testAccountUid,
                clientId = "existing-client-id",
                redirectUri = "https://existing.example.com/callback",
                logoutUri = "https://existing.example.com/logout",
                viewerUrl = "",
                identityProvider = "idp-00000000",
                scopes = listOf("openid", "email"),
            )
            coEvery { idpConfigRepository.findByAccountUid(testAccountUid) } returns existingConfig

            val createRequest = ExternalIdpRequestDto(
                issuerUrl = "https://issuer.example.com",
                authorizeUrl = "https://issuer.example.com/authorize",
                tokenUrl = "https://issuer.example.com/token",
                jwksUri = "https://issuer.example.com/.well-known/jwks.json",
                clientId = "test-oidc-client-id",
                callbackUrls = listOf("https://app.example.com/callback"),
            )

            val request = HttpRequest.POST("/v1/external-idp", createRequest)
            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(request, ExternalIdpResponseDto::class.java)
            }

            exception.status shouldBe HttpStatus.CONFLICT
        }

        "GET /v1/external-idp should return external IdP successfully" {
            val existingConfig = IdpConfig.create(
                accountUid = testAccountUid,
                clientId = "existing-client-id",
                redirectUri = "https://existing.example.com/callback",
                logoutUri = "https://existing.example.com/logout",
                viewerUrl = "",
                identityProvider = "idp-00000000",
                scopes = listOf("openid", "email"),
            )
            coEvery { idpConfigRepository.findByAccountUid(testAccountUid) } returns existingConfig

            val request = HttpRequest.GET<Any>("/v1/external-idp")
            val response = client.toBlocking().exchange(request, ExternalIdpResponseDto::class.java)

            response.status shouldBe HttpStatus.OK
            response.body() shouldNotBe null
            response.body()!!.accountUid shouldBe testAccountUid
            response.body()!!.clientId shouldBe "test-oidc-client-id"
        }

        "GET /v1/external-idp should return 404 when IdP not found" {
            coEvery { idpConfigRepository.findByAccountUid(testAccountUid) } returns null

            val request = HttpRequest.GET<Any>("/v1/external-idp")
            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(request, ExternalIdpResponseDto::class.java)
            }

            exception.status shouldBe HttpStatus.NOT_FOUND
        }

        "PUT /v1/external-idp should update external IdP successfully" {
            val existingConfig = IdpConfig.create(
                accountUid = testAccountUid,
                clientId = "existing-client-id",
                redirectUri = "https://existing.example.com/callback",
                logoutUri = "https://existing.example.com/logout",
                viewerUrl = "",
                identityProvider = "idp-00000000",
                scopes = listOf("openid", "email"),
            )
            // First call returns existing config (for delete), second call returns null (for create check)
            coEvery { idpConfigRepository.findByAccountUid(testAccountUid) } returns existingConfig andThen null

            val updateRequest = ExternalIdpRequestDto(
                issuerUrl = "https://new-issuer.example.com",
                authorizeUrl = "https://new-issuer.example.com/authorize",
                tokenUrl = "https://new-issuer.example.com/token",
                jwksUri = "https://new-issuer.example.com/.well-known/jwks.json",
                clientId = "new-oidc-client-id",
                callbackUrls = listOf("https://new-app.example.com/callback"),
                logoutUrls = listOf("https://new-app.example.com/logout"),
                scopes = listOf("openid", "email", "profile"),
            )

            val request = HttpRequest.PUT("/v1/external-idp", updateRequest)
            val response = client.toBlocking().exchange(request, ExternalIdpResponseDto::class.java)

            response.status shouldBe HttpStatus.OK
            response.body() shouldNotBe null
            response.body()!!.issuerUrl shouldBe updateRequest.issuerUrl
            response.body()!!.callbackUrls shouldBe updateRequest.callbackUrls
        }

        "PUT /v1/external-idp should return 404 when IdP not found" {
            coEvery { idpConfigRepository.findByAccountUid(testAccountUid) } returns null

            val updateRequest = ExternalIdpRequestDto(
                issuerUrl = "https://issuer.example.com",
                authorizeUrl = "https://issuer.example.com/authorize",
                tokenUrl = "https://issuer.example.com/token",
                jwksUri = "https://issuer.example.com/.well-known/jwks.json",
                clientId = "test-oidc-client-id",
                callbackUrls = listOf("https://app.example.com/callback"),
            )

            val request = HttpRequest.PUT("/v1/external-idp", updateRequest)
            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(request, ExternalIdpResponseDto::class.java)
            }

            exception.status shouldBe HttpStatus.NOT_FOUND
        }

        "DELETE /v1/external-idp should delete external IdP successfully" {
            val existingConfig = IdpConfig.create(
                accountUid = testAccountUid,
                clientId = "existing-client-id",
                redirectUri = "https://existing.example.com/callback",
                logoutUri = "https://existing.example.com/logout",
                viewerUrl = "",
                identityProvider = "idp-00000000",
                scopes = listOf("openid", "email"),
            )
            coEvery { idpConfigRepository.findByAccountUid(testAccountUid) } returns existingConfig

            val request = HttpRequest.DELETE<Any>("/v1/external-idp")
            val response = client.toBlocking().exchange(request, String::class.java)

            response.status shouldBe HttpStatus.NO_CONTENT
        }

        "DELETE /v1/external-idp should return 404 when IdP not found" {
            coEvery { idpConfigRepository.findByAccountUid(testAccountUid) } returns null

            val request = HttpRequest.DELETE<Any>("/v1/external-idp")
            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(request, String::class.java)
            }

            exception.status shouldBe HttpStatus.NOT_FOUND
        }
    }

    private fun setupDefaultMocks() {
        every { userSecurityContext.getCurrentUserUid() } returns testUserUid
        every { userSecurityContext.getAccountUid() } returns testAccountUid
        every { userSecurityContext.hasRootPermission() } returns false
        every { userSecurityContext.hasPermission(Permission.MANAGE_EXTERNAL_IDP) } returns true
        every { userSecurityContext.hasPermission(Permission.ROOT_ADMIN) } returns false

        coEvery { idpConfigRepository.findByAccountUid(any()) } returns null
        coEvery { idpConfigRepository.exists(any()) } returns false
        coEvery { idpConfigRepository.save(any()) } answers { firstArg() }

        val mockUserPoolClient = io.mockk.mockk<UserPoolClientType> {
            every { clientId() } returns "test-cognito-client-id"
            every { clientName() } returns "test-client"
            every { callbackURLs() } returns listOf("https://example.com/callback")
            every { logoutURLs() } returns listOf("https://example.com/logout")
        }

        val mockIdentityProvider = io.mockk.mockk<IdentityProviderType> {
            every { providerName() } returns "test-provider"
            every { providerDetails() } returns mapOf(
                "oidc_issuer" to "https://issuer.example.com",
                "authorize_url" to "https://issuer.example.com/authorize",
                "token_url" to "https://issuer.example.com/token",
                "jwks_uri" to "https://issuer.example.com/.well-known/jwks.json",
                "authorize_scopes" to "openid email profile",
                "client_id" to "test-oidc-client-id"
            )
            every { attributeMapping() } returns mapOf(
                "email" to "email",
                "username" to "sub"
            )
        }

        val createUserPoolClientResponse = io.mockk.mockk<CreateUserPoolClientResponse> {
            every { userPoolClient() } returns mockUserPoolClient
        }

        val describeUserPoolClientResponse = io.mockk.mockk<DescribeUserPoolClientResponse> {
            every { userPoolClient() } returns mockUserPoolClient
        }

        val describeIdentityProviderResponse = io.mockk.mockk<DescribeIdentityProviderResponse> {
            every { identityProvider() } returns mockIdentityProvider
        }

        coEvery { cognitoIdpService.createUserPoolClient(any(), any(), any(), any(), any(), any(), any()) } returns createUserPoolClientResponse
        coEvery { cognitoIdpService.describeUserPoolClient(any()) } returns describeUserPoolClientResponse
        coEvery { cognitoIdpService.describeIdentityProvider(any()) } returns describeIdentityProviderResponse
    }
}
