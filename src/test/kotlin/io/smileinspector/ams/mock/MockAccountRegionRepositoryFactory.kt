package io.smileinspector.ams.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.mockk.coEvery
import io.mockk.mockk
import io.smileinspector.ams.repository.AccountRegionRepository
import jakarta.inject.Singleton

@Factory
class MockAccountRegionRepositoryFactory {

    @Replaces(AccountRegionRepository::class)
    @Singleton
    fun mockAccountRegionRepository(): AccountRegionRepository {
        return mockk<AccountRegionRepository>(relaxed = true) {
            coEvery { findByAccountUid(any()) } returns null
            coEvery { findAllRegionSettings() } returns emptyList()
        }
    }
}
