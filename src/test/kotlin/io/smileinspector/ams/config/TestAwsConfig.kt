package io.smileinspector.ams.config

import io.micronaut.context.annotation.Bean
import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Property
import io.micronaut.context.annotation.Replaces
import jakarta.inject.Singleton
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.regions.Region

@Factory
class TestAwsConfig(
    @Property(name = "aws.region", defaultValue = "us-east-1") private val regionName: String,
    @Property(name = "aws.access-key", defaultValue = "test") private val accessKey: String,
    @Property(name = "aws.secret-key", defaultValue = "test") private val secretKey: String
) {

    @Replaces(AwsCredentialsProvider::class)
    @Bean
    @Singleton
    fun credentialsProvider(): AwsCredentialsProvider {
        return StaticCredentialsProvider.create(
            AwsBasicCredentials.create(accessKey, secretKey)
        )
    }

    @Replaces(Region::class)
    @Bean
    @Singleton
    fun region(): Region {
        return Region.of(regionName)
    }
}
