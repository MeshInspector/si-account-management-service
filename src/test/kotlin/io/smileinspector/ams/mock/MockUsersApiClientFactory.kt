package io.smileinspector.ams.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.mockk.mockk
import io.smileinspector.ams.client.UsersApiClient
import jakarta.inject.Singleton

@Factory
class MockUsersApiClientFactory {

    @Replaces(UsersApiClient::class)
    @Singleton
    fun mockUsersApiClient(): UsersApiClient = mockk(relaxed = true)
}
