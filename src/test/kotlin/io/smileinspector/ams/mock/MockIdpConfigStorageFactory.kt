package io.smileinspector.ams.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.mockk.coEvery
import io.mockk.mockk
import io.smileinspector.ams.repository.IdpConfigRepository
import jakarta.inject.Singleton

@Factory
class MockIdpConfigStorageFactory {

    @Replaces(IdpConfigRepository::class)
    @Singleton
    fun mockIdpConfigStorage(): IdpConfigRepository {
        return mockk<IdpConfigRepository>(relaxed = true) {
            coEvery { findByAccountUid(any()) } returns null
            coEvery { exists(any()) } returns false
            coEvery { save(any()) } answers { firstArg() }
            coEvery { delete(any()) } returns Unit
        }
    }
}
