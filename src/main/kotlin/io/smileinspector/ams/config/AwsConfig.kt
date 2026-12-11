package io.smileinspector.ams.config

import io.micronaut.context.annotation.Bean
import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Property
import jakarta.inject.Singleton
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider
import software.amazon.awssdk.regions.Region

@Factory
class AwsConfig(
    @Property(name = "aws.region", defaultValue = "us-east-1") private val regionName: String
) {

    @Bean
    @Singleton
    fun awsCredentialsProvider(): AwsCredentialsProvider {
        return DefaultCredentialsProvider.builder().build()
    }

    @Bean
    @Singleton
    fun region(): Region {
        return Region.of(regionName)
    }
}