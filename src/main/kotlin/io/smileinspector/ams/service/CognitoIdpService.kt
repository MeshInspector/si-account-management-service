package io.smileinspector.ams.service

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Property
import jakarta.inject.Singleton
import kotlinx.coroutines.future.await
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderAsyncClient
import software.amazon.awssdk.services.cognitoidentityprovider.model.CreateIdentityProviderRequest
import software.amazon.awssdk.services.cognitoidentityprovider.model.CreateIdentityProviderResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.CreateUserPoolClientRequest
import software.amazon.awssdk.services.cognitoidentityprovider.model.CreateUserPoolClientResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.DeleteIdentityProviderRequest
import software.amazon.awssdk.services.cognitoidentityprovider.model.DeleteUserPoolClientRequest
import software.amazon.awssdk.services.cognitoidentityprovider.model.DescribeIdentityProviderRequest
import software.amazon.awssdk.services.cognitoidentityprovider.model.DescribeIdentityProviderResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.DescribeUserPoolClientRequest
import software.amazon.awssdk.services.cognitoidentityprovider.model.DescribeUserPoolClientResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.IdentityProviderTypeType
import software.amazon.awssdk.services.cognitoidentityprovider.model.UpdateIdentityProviderRequest
import software.amazon.awssdk.services.cognitoidentityprovider.model.UpdateIdentityProviderResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.UpdateUserPoolClientRequest
import software.amazon.awssdk.services.cognitoidentityprovider.model.UpdateUserPoolClientResponse

private val logger = KotlinLogging.logger {}

@Singleton
class CognitoIdpService(
    private val cognitoClient: CognitoIdentityProviderAsyncClient,
    @Property(name = "cognito.user-pool-id") private val userPoolId: String,
    @Property(name = "cognito.refresh-token-validity-days") private val refreshTokenValidityDays: Int,
) {

    suspend fun createIdentityProvider(
        providerName: String,
        issuerUrl: String,
        authorizeUrl: String,
        tokenUrl: String,
        jwksUri: String,
        clientId: String,
        clientSecret: String? = null,
        userInfoUrl: String? = null,
        attributeMapping: Map<String, String> = DEFAULT_ATTRIBUTE_MAPPING,
        scopes: List<String> = DEFAULT_SCOPES,
    ): CreateIdentityProviderResponse {
        logger.info { "Creating OIDC identity provider: $providerName for user pool: $userPoolId, issuerUrl: $issuerUrl, clientId: $clientId, scopes: ${scopes.joinToString(", ")}" }

        val providerDetails = buildOidcProviderDetails(
            issuerUrl = issuerUrl,
            authorizeUrl = authorizeUrl,
            tokenUrl = tokenUrl,
            jwksUri = jwksUri,
            clientId = clientId,
            clientSecret = clientSecret,
            userInfoUrl = userInfoUrl,
            scopes = scopes
        )

        val request = CreateIdentityProviderRequest.builder()
            .userPoolId(userPoolId)
            .providerName(providerName)
            .providerType(IdentityProviderTypeType.OIDC)
            .providerDetails(providerDetails)
            .attributeMapping(attributeMapping)
            .build()

        val response = cognitoClient.createIdentityProvider(request).await()
        logger.info { "Created identity provider: ${response.identityProvider().providerName()}" }

        return response
    }

    suspend fun updateIdentityProvider(
        providerName: String,
        issuerUrl: String,
        authorizeUrl: String,
        tokenUrl: String,
        jwksUri: String,
        clientId: String,
        clientSecret: String? = null,
        userInfoUrl: String? = null,
        attributeMapping: Map<String, String>,
        scopes: List<String>,
    ): UpdateIdentityProviderResponse {
        logger.info { "Updating OIDC identity provider: $providerName" }

        val providerDetails = buildOidcProviderDetails(
            issuerUrl = issuerUrl,
            authorizeUrl = authorizeUrl,
            tokenUrl = tokenUrl,
            jwksUri = jwksUri,
            clientId = clientId,
            clientSecret = clientSecret,
            userInfoUrl = userInfoUrl,
            scopes = scopes
        )

        val request = UpdateIdentityProviderRequest.builder()
            .userPoolId(userPoolId)
            .providerName(providerName)
            .providerDetails(providerDetails)
            .attributeMapping(attributeMapping)
            .build()

        val response = cognitoClient.updateIdentityProvider(request).await()
        logger.info { "Updated identity provider: ${response.identityProvider().providerName()}" }

        return response
    }

    suspend fun deleteIdentityProvider(providerName: String) {
        logger.info { "Deleting identity provider: $providerName from user pool: $userPoolId" }

        val request = DeleteIdentityProviderRequest.builder()
            .userPoolId(userPoolId)
            .providerName(providerName)
            .build()

        cognitoClient.deleteIdentityProvider(request).await()
        logger.info { "Deleted identity provider: $providerName" }
    }

    suspend fun describeIdentityProvider(providerName: String): DescribeIdentityProviderResponse {
        logger.debug { "Describing identity provider: $providerName" }

        val request = DescribeIdentityProviderRequest.builder()
            .userPoolId(userPoolId)
            .providerName(providerName)
            .build()

        return cognitoClient.describeIdentityProvider(request).await()
    }

    suspend fun createUserPoolClient(
        clientName: String,
        supportedIdentityProviders: List<String> = emptyList(),
        callbackUrls: List<String> = emptyList(),
        logoutUrls: List<String> = emptyList(),
        allowedOAuthFlows: List<String> = listOf("code"),
        allowedOAuthScopes: List<String> = listOf("openid", "email", "profile"),
        generateSecret: Boolean = false,
    ): CreateUserPoolClientResponse {
        logger.info { "Creating user pool client: $clientName for user pool: $userPoolId" }

        val request = CreateUserPoolClientRequest.builder()
            .userPoolId(userPoolId)
            .clientName(clientName)
            .generateSecret(generateSecret)
            .supportedIdentityProviders(supportedIdentityProviders)
            .callbackURLs(callbackUrls)
            .logoutURLs(logoutUrls)
            .allowedOAuthFlowsUserPoolClient(true)
            .allowedOAuthFlowsWithStrings(allowedOAuthFlows)
            .allowedOAuthScopes(allowedOAuthScopes)
            .refreshTokenValidity(refreshTokenValidityDays)
            .build()

        val response = cognitoClient.createUserPoolClient(request).await()
        logger.info { "Created user pool client: ${response.userPoolClient().clientName()} with ID: ${response.userPoolClient().clientId()}" }

        return response
    }

    suspend fun updateUserPoolClient(
        clientId: String,
        clientName: String,
        supportedIdentityProviders: List<String>,
        callbackUrls: List<String>,
        logoutUrls: List<String>,
        allowedOAuthFlows: List<String> = listOf("code"),
        allowedOAuthScopes: List<String> = listOf("openid", "email", "profile"),
    ): UpdateUserPoolClientResponse {
        logger.info { "Updating user pool client: $clientId" }

        val request = UpdateUserPoolClientRequest.builder()
            .userPoolId(userPoolId)
            .clientId(clientId)
            .clientName(clientName)
            .supportedIdentityProviders(supportedIdentityProviders)
            .callbackURLs(callbackUrls)
            .logoutURLs(logoutUrls)
            .allowedOAuthFlowsUserPoolClient(true)
            .allowedOAuthFlowsWithStrings(allowedOAuthFlows)
            .allowedOAuthScopes(allowedOAuthScopes)
            .build()

        val response = cognitoClient.updateUserPoolClient(request).await()
        logger.info { "Updated user pool client: ${response.userPoolClient().clientName()}" }

        return response
    }

    suspend fun deleteUserPoolClient(clientId: String) {
        logger.info { "Deleting user pool client: $clientId from user pool: $userPoolId" }

        val request = DeleteUserPoolClientRequest.builder()
            .userPoolId(userPoolId)
            .clientId(clientId)
            .build()

        cognitoClient.deleteUserPoolClient(request).await()
        logger.info { "Deleted user pool client: $clientId" }
    }

    suspend fun describeUserPoolClient(clientId: String): DescribeUserPoolClientResponse {
        logger.debug { "Describing user pool client: $clientId" }

        val request = DescribeUserPoolClientRequest.builder()
            .userPoolId(userPoolId)
            .clientId(clientId)
            .build()

        return cognitoClient.describeUserPoolClient(request).await()
    }

    private fun buildOidcProviderDetails(
        issuerUrl: String,
        authorizeUrl: String,
        tokenUrl: String,
        jwksUri: String,
        clientId: String,
        clientSecret: String?,
        userInfoUrl: String?,
        scopes: List<String>,
    ): Map<String, String> {
        val details = mutableMapOf<String, String>()

        details["oidc_issuer"] = issuerUrl
        details["client_id"] = clientId
        details["authorize_scopes"] = scopes.joinToString(" ")

        details["authorize_url"] = authorizeUrl
        details["jwks_uri"] = jwksUri
        details["token_url"] = tokenUrl

        clientSecret?.let { details["client_secret"] = it }
        userInfoUrl?.let { details["attributes_url"] = it } // Can be taken from OIDC discovery but allowing override for providers with non-standard endpoints

        // Required for OIDC auto-discovery
        details["attributes_request_method"] = "GET"

        return details
    }

    companion object {
        val DEFAULT_ATTRIBUTE_MAPPING = mapOf(
            "email" to "email",
            "email_verified" to "email_verified",
            "preferred_username" to "preferred_username",
            "profile" to "profile",
            "username" to "sub"
        )

        val DEFAULT_SCOPES = listOf("openid", "email", "profile")
    }
}
