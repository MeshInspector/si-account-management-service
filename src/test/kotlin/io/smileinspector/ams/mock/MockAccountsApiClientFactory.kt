package io.smileinspector.ams.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.mockk.mockk
import io.smileinspector.ams.client.AccountsApiClient
import jakarta.inject.Singleton

@Factory
class MockAccountsApiClientFactory {

    @Replaces(AccountsApiClient::class)
    @Singleton
    fun mockAccountsApiClient(): AccountsApiClient = mockk(relaxed = true)
}
