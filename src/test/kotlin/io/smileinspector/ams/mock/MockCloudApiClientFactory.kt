package io.smileinspector.ams.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.smileinspector.ams.auth.permission.Permission
import io.smileinspector.ams.client.CloudApiClient
import io.smileinspector.ams.client.dto.AccountDto
import io.smileinspector.ams.client.dto.PermissionsResponseDto
import io.smileinspector.ams.client.dto.UserExistsRequestDto
import io.smileinspector.ams.client.dto.UserExistsResponseDto
import io.smileinspector.ams.client.dto.UsersLimitDto
import jakarta.inject.Singleton
import java.util.UUID

@Factory
class MockCloudApiClientFactory {

    @Replaces(CloudApiClient::class)
    @Singleton
    fun mockCloudApiClient(): CloudApiClient {
        val defaultPermissionsDto = mockk<PermissionsResponseDto>(relaxed = true) {
            every { permissions } returns listOf(PermissionsResponseDto.Permission(permissionUid = UUID.randomUUID(), permissionCode = Permission.ACCOUNT_ADMIN))
        }
        val defaultAccountDto = mockk<AccountDto>(relaxed = true) {
            every { uid } returns UUID.randomUUID()
            every { accountName } returns "Test Account"
            every { appName } returns "TestApplication"
            every { disabled } returns false
        }
        val client = mockk<CloudApiClient>(relaxed = true) {
            coEvery { fetchPermissions(any<String>()) } returns defaultPermissionsDto
            coEvery { fetchAccount(any<UUID>()) } returns defaultAccountDto
            coEvery { existsByEmail(any<UserExistsRequestDto>()) } returns UserExistsResponseDto(exists = false)
            coEvery { fetchUsersLimit(any<UUID>()) } returns UsersLimitDto(current = 0, max = null)
        }

        return client
    }
}
