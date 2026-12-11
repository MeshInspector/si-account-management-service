package io.smileinspector.ams.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.mockk.coEvery
import io.mockk.mockk
import io.smileinspector.ams.repository.AccountKeyConfigRepository
import jakarta.inject.Singleton

@Factory
class MockAccountKeyConfigRepositoryFactory {

    @Replaces(AccountKeyConfigRepository::class)
    @Singleton
    fun mockAccountKeyConfigRepository(): AccountKeyConfigRepository {
        return mockk<AccountKeyConfigRepository>(relaxed = true) {
            coEvery { findByAccountUid(any()) } returns null
            coEvery { save(any()) } answers { firstArg() }
        }
    }
}
