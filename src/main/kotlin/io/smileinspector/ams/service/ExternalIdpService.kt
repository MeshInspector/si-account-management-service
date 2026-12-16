package io.smileinspector.ams.service

import io.github.oshai.kotlinlogging.KotlinLogging
import io.smileinspector.ams.auth.context.UserSecurityContext
import io.smileinspector.ams.dto.ExternalIdpRequestDto
import io.smileinspector.ams.dto.ExternalIdpResponseDto
import io.smileinspector.ams.entity.AccountKeyConfig
import io.smileinspector.ams.entity.ExternalIdpProvider
import io.smileinspector.ams.entity.IdpConfig
import io.smileinspector.ams.exception.ExternalIdpAlreadyExistsException
import io.smileinspector.ams.exception.ObjectNotFoundException
import io.smileinspector.ams.repository.AccountKeyConfigRepository
import io.smileinspector.ams.repository.IdpConfigRepository
import io.micronaut.context.annotation.Property
import jakarta.inject.Singleton
import java.util.UUID

private val logger = KotlinLogging.logger {}

@Singleton
class ExternalIdpService(
    private val cognitoIdpService: CognitoIdpService,
    private val keycloakExternalIdpService: KeycloakExternalIdpService,
    private val userSecurityContext: UserSecurityContext,
    private val idpConfigRepository: IdpConfigRepository,
    private val accessControlService: AccessControlService,
    private val accountKeyConfigRepository: AccountKeyConfigRepository,
    @Property(name = "external-idp.alternate-viewer-url-account-uids", defaultValue = "")
    private val alternateViewerUrlAccountUidsRaw: String,
    @Property(name = "external-idp.default-provider", defaultValue = "COGNITO")
    private val defaultProviderRaw: String,
) {
    private val alternateViewerUrlAccountUids: Set<String> =
        alternateViewerUrlAccountUidsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    private val defaultProvider: ExternalIdpProvider
        get() = ExternalIdpProvider.parse(defaultProviderRaw)
            .takeIf { it != ExternalIdpProvider.KEYCLOAK || keycloakExternalIdpService.enabled }
            ?: ExternalIdpProvider.COGNITO

    suspend fun createExternalIdp(inputAccountUid: UUID?, request: ExternalIdpRequestDto): ExternalIdpResponseDto {
        val accountUid = resolveAndValidateAccountUid(inputAccountUid)
        return createExternalIdp(accountUid, request, defaultProvider)
    }

    private suspend fun createExternalIdp(
        accountUid: UUID,
        request: ExternalIdpRequestDto,
        provider: ExternalIdpProvider,
    ): ExternalIdpResponseDto {
        logger.info { "Creating external IdP for account: $accountUid, active provider: $provider" }

        val existingConfig = idpConfigRepository.findByAccountUid(accountUid)
        if (existingConfig != null) {
            throw ExternalIdpAlreadyExistsException("External IdP already exists for account: $accountUid")
        }

        var createdIdentityProviderName: String? = null
        var createdUserPoolClientId: String? = null
        var createdKeycloakIdpAlias: String? = null
        var createdKeycloakClientId: String? = null
        val providerName = createProviderName(accountUid)
        try {
            cognitoIdpService.createIdentityProvider(
                providerName = providerName,
                issuerUrl = request.issuerUrl,
                authorizeUrl = request.authorizeUrl,
                tokenUrl = request.tokenUrl,
                jwksUri = request.jwksUri,
                clientId = request.clientId,
                clientSecret = request.clientSecret,
                userInfoUrl = request.userInfoUrl,
                attributeMapping = request.attributeMappings.ifEmpty { CognitoIdpService.DEFAULT_ATTRIBUTE_MAPPING },
                scopes = request.scopes,
            )
            createdIdentityProviderName = providerName

            val clientResponse = cognitoIdpService.createUserPoolClient(
                clientName = providerName,
                supportedIdentityProviders = listOf(providerName),
                callbackUrls = request.callbackUrls,
                logoutUrls = request.logoutUrls,
            )

            createdUserPoolClientId = clientResponse.userPoolClient().clientId()

            val viewerUrl = viewerUrlFor(accountUid)

            if (keycloakExternalIdpService.enabled) {
                keycloakExternalIdpService.createIdentityProvider(
                    alias = providerName,
                    accountUid = accountUid,
                    issuerUrl = request.issuerUrl,
                    authorizeUrl = request.authorizeUrl,
                    tokenUrl = request.tokenUrl,
                    jwksUri = request.jwksUri,
                    clientId = request.clientId,
                    clientSecret = request.clientSecret,
                    userInfoUrl = request.userInfoUrl,
                    scopes = request.scopes,
                )
                createdKeycloakIdpAlias = providerName

                val keycloakClientId = KeycloakExternalIdpService.embedClientId(accountUid)
                keycloakExternalIdpService.createClient(
                    clientId = keycloakClientId,
                    identityProviderAlias = providerName,
                    callbackUrls = request.callbackUrls,
                    logoutUrls = request.logoutUrls,
                    viewerUrl = viewerUrl.ifBlank { null },
                )
                createdKeycloakClientId = keycloakClientId
            }

            val idpConfig = IdpConfig.create(
                accountUid = accountUid,
                clientId = createdUserPoolClientId,
                redirectUri = request.callbackUrls.firstOrNull() ?: "",
                logoutUri = request.logoutUrls.firstOrNull() ?: "",
                viewerUrl = viewerUrl,
                identityProvider = providerName,
                scopes = request.scopes,
                provider = provider,
                keycloakClientId = createdKeycloakClientId.orEmpty(),
            )
            idpConfigRepository.save(idpConfig)
        } catch (e: Exception) {
            createdKeycloakClientId?.let { clientId ->
                runCatching { keycloakExternalIdpService.deleteEmbedClient(clientId) }
                    .onFailure { logger.warn(it) { "Failed to rollback Keycloak client for account: $accountUid, clientId: $clientId" } }
            }

            createdKeycloakIdpAlias?.let { alias ->
                runCatching { keycloakExternalIdpService.deleteIdentityProvider(alias) }
                    .onFailure { logger.warn(it) { "Failed to rollback Keycloak identity provider for account: $accountUid, alias: $alias" } }
            }

            createdIdentityProviderName?.let { identityProviderName ->
                runCatching { cognitoIdpService.deleteIdentityProvider(identityProviderName) }
                    .onFailure { deleteError ->
                        logger.warn(deleteError) {
                            "Failed to rollback identity provider for account: $accountUid, providerName: $identityProviderName"
                        }
                    }
            }

            createdUserPoolClientId?.let { clientId ->
                runCatching { cognitoIdpService.deleteUserPoolClient(clientId) }
                    .onFailure {
                        deleteError -> logger.warn(deleteError) {
                            "Failed to rollback user pool client for account: $accountUid, clientId: $clientId"
                        }
                    }
            }

            logger.error(e) { "Failed to create external IdP for account: $accountUid" }
            throw e
        }

        // Ensure there's an account key config for this account, as it's required for embedded viewer widget usage.
        // This is a temporary measure and should be replaced with a proper account key management strategy.
        if (!accountKeyConfigRepository.existsForAccount(accountUid)) {
            accountKeyConfigRepository.save(
                AccountKeyConfig.create(
                    accountKey = UUID.randomUUID().toString(),
                    accountUid = accountUid
                )
            )
        }

        logger.info {
            "External IdP created for account: $accountUid, cognitoClientId: $createdUserPoolClientId, " +
                "keycloakClientId: $createdKeycloakClientId, active provider: $provider"
        }

        return ExternalIdpResponseDto(
            accountUid = accountUid,
            clientId = createdUserPoolClientId,
            clientSecret = request.clientSecret,
            userInfoUrl = request.userInfoUrl,
            identityProvider = providerName,
            issuerUrl = request.issuerUrl,
            authorizeUrl = request.authorizeUrl,
            tokenUrl = request.tokenUrl,
            jwksUri = request.jwksUri,
            callbackUrls = request.callbackUrls,
            logoutUrls = request.logoutUrls,
            scopes = request.scopes,
            attributeMappings = request.attributeMappings.ifEmpty { CognitoIdpService.DEFAULT_ATTRIBUTE_MAPPING },
            provider = provider.name,
        )
    }

    suspend fun updateExternalIdp(inputAccountUid: UUID?, request: ExternalIdpRequestDto): ExternalIdpResponseDto {
        val accountUid = resolveAndValidateAccountUid(inputAccountUid)
        logger.info { "Updating external IdP for account: $accountUid" }

        val existingConfig = idpConfigRepository.findByAccountUid(accountUid)
            ?: throw ObjectNotFoundException("External IdP not found for account: $accountUid")
        deleteExisting(accountUid, existingConfig)
        return createExternalIdp(accountUid, request, existingConfig.activeProvider())
    }

    suspend fun deleteExternalIdp(inputAccountUid: UUID?) {
        val accountUid = resolveAndValidateAccountUid(inputAccountUid)
        val existingConfig = idpConfigRepository.findByAccountUid(accountUid)
            ?: throw ObjectNotFoundException("External IdP not found for account: $accountUid")
        deleteExisting(accountUid, existingConfig)
    }

    private suspend fun deleteExisting(accountUid: UUID, existingConfig: IdpConfig) {
        logger.info { "Deleting external IdP for account: $accountUid" }

        val providerName = createProviderName(accountUid)

        if (existingConfig.clientId.isNotBlank()) {
            cognitoIdpService.deleteUserPoolClient(existingConfig.clientId)
            cognitoIdpService.deleteIdentityProvider(providerName)
        }
        if (existingConfig.keycloakClientId.isNotBlank()) {
            keycloakExternalIdpService.deleteEmbedClient(existingConfig.keycloakClientId)
            keycloakExternalIdpService.deleteIdentityProvider(providerName)
        }
        idpConfigRepository.delete(accountUid)

        logger.info { "External IdP deleted for account: $accountUid" }
    }

    suspend fun getExternalIdp(inputAccountUid: UUID?): ExternalIdpResponseDto? {
        val accountUid = resolveAndValidateAccountUid(inputAccountUid)
        logger.info { "Getting external IdP for account: $accountUid" }

        val idpConfig = idpConfigRepository.findByAccountUid(accountUid) ?: return null
        val providerName = createProviderName(accountUid)

        return when (idpConfig.activeProvider()) {
            ExternalIdpProvider.KEYCLOAK -> describeKeycloak(accountUid, providerName, idpConfig)
            ExternalIdpProvider.COGNITO -> describeCognito(accountUid, providerName, idpConfig)
        }
    }

    suspend fun switchProvider(accountUid: UUID, provider: ExternalIdpProvider): ExternalIdpResponseDto {
        if (!userSecurityContext.hasRootPermission()) {
            throw IllegalAccessException("Only a root admin can switch the identity provider of account $accountUid")
        }
        accessControlService.ensureAccountRegionAccessible(accountUid)
        val idpConfig = idpConfigRepository.findByAccountUid(accountUid)
            ?: throw ObjectNotFoundException("External IdP not found for account: $accountUid")
        val providerName = createProviderName(accountUid)

        when (provider) {
            ExternalIdpProvider.KEYCLOAK -> {
                require(keycloakExternalIdpService.enabled) { "Keycloak is not configured in this environment" }
                if (idpConfig.keycloakClientId.isBlank()) {
                    idpConfig.keycloakClientId = copyCognitoIdpToKeycloak(accountUid, providerName, idpConfig)
                }
            }
            ExternalIdpProvider.COGNITO -> require(idpConfig.clientId.isNotBlank()) {
                "Account $accountUid has no Cognito copy of its identity provider to switch back to"
            }
        }

        idpConfig.provider = provider.name
        idpConfigRepository.save(idpConfig)
        logger.info { "External IdP of account $accountUid now runs through $provider" }

        return when (provider) {
            ExternalIdpProvider.KEYCLOAK -> describeKeycloak(accountUid, providerName, idpConfig)
            ExternalIdpProvider.COGNITO -> describeCognito(accountUid, providerName, idpConfig)
        }
    }

    private suspend fun copyCognitoIdpToKeycloak(accountUid: UUID, providerName: String, idpConfig: IdpConfig): String {
        logger.info { "Copying Cognito identity provider $providerName of account $accountUid to Keycloak" }
        val details = cognitoIdpService.describeIdentityProvider(providerName).identityProvider().providerDetails()
        val userPoolClient = cognitoIdpService.describeUserPoolClient(idpConfig.clientId).userPoolClient()
        val keycloakClientId = KeycloakExternalIdpService.embedClientId(accountUid)

        keycloakExternalIdpService.createIdentityProvider(
            alias = providerName,
            accountUid = accountUid,
            issuerUrl = details["oidc_issuer"].orEmpty(),
            authorizeUrl = details["authorize_url"].orEmpty(),
            tokenUrl = details["token_url"].orEmpty(),
            jwksUri = details["jwks_uri"].orEmpty(),
            clientId = details["client_id"].orEmpty(),
            clientSecret = details["client_secret"],
            userInfoUrl = details["attributes_url"],
            scopes = details["authorize_scopes"]?.split(" ")?.filter { it.isNotBlank() } ?: DEFAULT_SCOPES,
        )
        try {
            keycloakExternalIdpService.createClient(
                clientId = keycloakClientId,
                identityProviderAlias = providerName,
                callbackUrls = userPoolClient.callbackURLs() ?: emptyList(),
                logoutUrls = userPoolClient.logoutURLs() ?: emptyList(),
                viewerUrl = idpConfig.viewerUrl.ifBlank { null },
            )
        } catch (e: Exception) {
            runCatching { keycloakExternalIdpService.deleteIdentityProvider(providerName) }
                .onFailure { logger.warn(it) { "Failed to rollback Keycloak identity provider $providerName" } }
            throw e
        }
        return keycloakClientId
    }

    private suspend fun describeCognito(accountUid: UUID, providerName: String, idpConfig: IdpConfig): ExternalIdpResponseDto {
        val identityProvider = cognitoIdpService.describeIdentityProvider(providerName).identityProvider()
        val providerDetails = identityProvider.providerDetails()
        val attributeMappings = identityProvider.attributeMapping()

        val userPoolClient = cognitoIdpService.describeUserPoolClient(idpConfig.clientId).userPoolClient()

        return ExternalIdpResponseDto(
            accountUid = accountUid,
            clientId = providerDetails["client_id"] ?: "",
            clientSecret = providerDetails["client_secret"],
            userInfoUrl = providerDetails["attributes_url"],
            identityProvider = providerName,
            issuerUrl = providerDetails["oidc_issuer"] ?: "",
            authorizeUrl = providerDetails["authorize_url"] ?: "",
            tokenUrl = providerDetails["token_url"] ?: "",
            jwksUri = providerDetails["jwks_uri"] ?: "",
            callbackUrls = userPoolClient.callbackURLs() ?: emptyList(),
            logoutUrls = userPoolClient.logoutURLs() ?: emptyList(),
            scopes = providerDetails["authorize_scopes"]?.split(" ") ?: emptyList(),
            attributeMappings = attributeMappings ?: emptyMap(),
            provider = ExternalIdpProvider.COGNITO.name,
        )
    }

    private suspend fun describeKeycloak(accountUid: UUID, providerName: String, idpConfig: IdpConfig): ExternalIdpResponseDto {
        val idp = keycloakExternalIdpService.describeIdentityProvider(providerName)
            ?: throw ObjectNotFoundException("Keycloak identity provider $providerName not found for account: $accountUid")
        val client = keycloakExternalIdpService.describeEmbedClient(idpConfig.keycloakClientId)
            ?: throw ObjectNotFoundException("Keycloak client ${idpConfig.keycloakClientId} not found for account: $accountUid")

        return ExternalIdpResponseDto(
            accountUid = accountUid,
            clientId = idp.clientId,
            clientSecret = null,
            userInfoUrl = idp.userInfoUrl,
            identityProvider = providerName,
            issuerUrl = idp.issuerUrl,
            authorizeUrl = idp.authorizeUrl,
            tokenUrl = idp.tokenUrl,
            jwksUri = idp.jwksUri,
            callbackUrls = client.callbackUrls,
            logoutUrls = client.logoutUrls,
            scopes = idp.scopes,
            attributeMappings = emptyMap(),
            provider = ExternalIdpProvider.KEYCLOAK.name,
        )
    }

    suspend fun exists(accountUid: UUID): Boolean {
        return idpConfigRepository.exists(accountUid)
    }

    private fun viewerUrlFor(accountUid: UUID): String =
        if (alternateViewerUrlAccountUids.contains(accountUid.toString())) "https://mirror-viewer.smileinspector.io" else ""

    private suspend fun resolveAndValidateAccountUid(inputAccountUid: UUID?): UUID {
        val accountUid = inputAccountUid ?: userSecurityContext.getAccountUid()

        if (!accessControlService.canManageExternalIdp(accountUid)) {
            logger.warn { "User ${userSecurityContext.getCurrentUserUid()} attempted to manage external IdP for account: $accountUid" }
            throw IllegalAccessException("Insufficient permissions to manage external IdP for account $accountUid")
        }

        return accountUid
    }

    companion object {
        private const val EXTERNAL_IDP_PREFIX = "idp-"
        private val DEFAULT_SCOPES = listOf("openid", "email", "profile")

        fun createProviderName(accountUid: UUID): String {
            return "$EXTERNAL_IDP_PREFIX${accountUid.toString().take(8)}" // AWS has a limit of 32 chars for the provider name
        }
    }
}
