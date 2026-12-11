package io.smileinspector.ams.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.mockk.mockk
import io.smileinspector.ams.auth.context.UserSecurityContext
import jakarta.inject.Singleton

@Factory
class MockUserSecurityContextFactory {

    @Singleton
    @Replaces(UserSecurityContext::class)
    fun mockUserSecurityContext(): UserSecurityContext {
        return mockk<UserSecurityContext>(relaxed = true)
    }
}
