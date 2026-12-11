package io.smileinspector.ams.config

import io.micronaut.context.annotation.Bean
import io.micronaut.context.annotation.Factory
import jakarta.inject.Singleton
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedAsyncClient
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.cloudwatch.CloudWatchClient
import software.amazon.awssdk.services.dynamodb.DynamoDbAsyncClient

@Factory
class DynamoDbConfig {

    @Bean
    @Singleton
    fun dynamoDbEnhancedAsyncClient(
        region: Region,
        credentialsProvider: AwsCredentialsProvider
    ): DynamoDbEnhancedAsyncClient {
        val dynamoDbClient = DynamoDbAsyncClient.builder()
            .region(region)
            .credentialsProvider(credentialsProvider)
            .build()

        return DynamoDbEnhancedAsyncClient.builder()
            .dynamoDbClient(dynamoDbClient)
            .build()
    }

    @Bean
    @Singleton
    fun cloudWatchClient(
        region: Region,
        credentialsProvider: AwsCredentialsProvider
    ): CloudWatchClient {
        return CloudWatchClient.builder()
            .region(region)
            .credentialsProvider(credentialsProvider)
            .build()
    }
}
