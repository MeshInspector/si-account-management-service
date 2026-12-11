package io.smileinspector.ams.config

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import jakarta.inject.Singleton
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderAsyncClient

@Factory
class TestCognitoConfig {

    @Replaces(CognitoIdentityProviderAsyncClient::class)
    @Singleton
    fun cognitoIdentityProviderAsyncClient(
        region: Region,
        credentialsProvider: AwsCredentialsProvider
    ): CognitoIdentityProviderAsyncClient {
        return CognitoIdentityProviderAsyncClient.builder()
            .region(region)
            .credentialsProvider(credentialsProvider)
            .build()
    }
}
