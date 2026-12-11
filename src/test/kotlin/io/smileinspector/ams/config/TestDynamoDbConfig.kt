package io.smileinspector.ams.config

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Property
import io.micronaut.context.annotation.Replaces
import jakarta.inject.Singleton
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedAsyncClient
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.cloudwatch.CloudWatchClient
import software.amazon.awssdk.services.dynamodb.DynamoDbAsyncClient
import java.net.URI

@Factory
class TestDynamoDbConfig(
    @Property(name = "dynamodb.endpoint", defaultValue = "http://localhost:4566") private val endpoint: String,
) {

    @Replaces(DynamoDbAsyncClient::class)
    @Singleton
    fun dynamoDbAsyncClient(
        region: Region,
        credentialsProvider: AwsCredentialsProvider
    ): DynamoDbAsyncClient {
        return DynamoDbAsyncClient.builder()
            .region(region)
            .endpointOverride(URI.create(endpoint))
            .credentialsProvider(credentialsProvider)
            .build()
    }

    @Replaces(DynamoDbEnhancedAsyncClient::class)
    @Singleton
    fun dynamoDbEnhancedAsyncClient(dynamoDbClient: DynamoDbAsyncClient): DynamoDbEnhancedAsyncClient {
        return DynamoDbEnhancedAsyncClient.builder()
            .dynamoDbClient(dynamoDbClient)
            .build()
    }

    @Replaces(CloudWatchClient::class)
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
