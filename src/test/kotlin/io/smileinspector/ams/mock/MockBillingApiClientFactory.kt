package io.smileinspector.ams.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.mockk.mockk
import io.smileinspector.ams.client.BillingApiClient
import jakarta.inject.Singleton

@Factory
class MockBillingApiClientFactory {

    @Replaces(BillingApiClient::class)
    @Singleton
    fun mockBillingApiClient(): BillingApiClient = mockk(relaxed = true)
}
