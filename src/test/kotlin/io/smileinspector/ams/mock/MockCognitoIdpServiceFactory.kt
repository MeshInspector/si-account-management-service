package io.smileinspector.ams.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.smileinspector.ams.service.CognitoIdpService
import jakarta.inject.Singleton
import software.amazon.awssdk.services.cognitoidentityprovider.model.CreateIdentityProviderResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.CreateUserPoolClientResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.DescribeIdentityProviderResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.DescribeUserPoolClientResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.IdentityProviderType
import software.amazon.awssdk.services.cognitoidentityprovider.model.UpdateIdentityProviderResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.UpdateUserPoolClientResponse
import software.amazon.awssdk.services.cognitoidentityprovider.model.UserPoolClientType

@Factory
class MockCognitoIdpServiceFactory {

    @Replaces(CognitoIdpService::class)
    @Singleton
    fun mockCognitoIdpService(): CognitoIdpService {
        val mockUserPoolClient = mockk<UserPoolClientType> {
            every { clientId() } returns "test-cognito-client-id"
            every { clientName() } returns "test-client"
            every { callbackURLs() } returns listOf("https://example.com/callback")
            every { logoutURLs() } returns listOf("https://example.com/logout")
        }

        val mockIdentityProvider = mockk<IdentityProviderType> {
            every { providerName() } returns "test-provider"
            every { providerDetails() } returns mapOf(
                "oidc_issuer" to "https://issuer.example.com",
                "authorize_url" to "https://issuer.example.com/authorize",
                "token_url" to "https://issuer.example.com/token",
                "jwks_uri" to "https://issuer.example.com/.well-known/jwks.json",
                "authorize_scopes" to "openid email profile"
            )
            every { attributeMapping() } returns mapOf(
                "email" to "email",
                "username" to "sub"
            )
        }

        val createUserPoolClientResponse = mockk<CreateUserPoolClientResponse> {
            every { userPoolClient() } returns mockUserPoolClient
        }

        val describeUserPoolClientResponse = mockk<DescribeUserPoolClientResponse> {
            every { userPoolClient() } returns mockUserPoolClient
        }

        val createIdentityProviderResponse = mockk<CreateIdentityProviderResponse> {
            every { identityProvider() } returns mockIdentityProvider
        }

        val describeIdentityProviderResponse = mockk<DescribeIdentityProviderResponse> {
            every { identityProvider() } returns mockIdentityProvider
        }

        val updateIdentityProviderResponse = mockk<UpdateIdentityProviderResponse> {
            every { identityProvider() } returns mockIdentityProvider
        }

        val updateUserPoolClientResponse = mockk<UpdateUserPoolClientResponse> {
            every { userPoolClient() } returns mockUserPoolClient
        }

        return mockk<CognitoIdpService>(relaxed = true) {
            coEvery { createUserPoolClient(any(), any(), any(), any(), any(), any(), any()) } returns createUserPoolClientResponse
            coEvery { createIdentityProvider(any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns createIdentityProviderResponse
            coEvery { describeUserPoolClient(any()) } returns describeUserPoolClientResponse
            coEvery { describeIdentityProvider(any()) } returns describeIdentityProviderResponse
            coEvery { updateIdentityProvider(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } returns updateIdentityProviderResponse
            coEvery { updateUserPoolClient(any(), any(), any(), any(), any(), any(), any()) } returns updateUserPoolClientResponse
            coEvery { deleteUserPoolClient(any()) } returns Unit
            coEvery { deleteIdentityProvider(any()) } returns Unit
        }
    }
}
