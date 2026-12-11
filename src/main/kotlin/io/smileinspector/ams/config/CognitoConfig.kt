package io.smileinspector.ams.config

import io.micronaut.context.annotation.Bean
import io.micronaut.context.annotation.Factory
import jakarta.inject.Singleton
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderAsyncClient

@Factory
class CognitoConfig {

    @Bean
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
