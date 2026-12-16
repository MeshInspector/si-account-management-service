package io.smileinspector.ams.client

import io.micronaut.http.HttpHeaders
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.Header
import io.micronaut.http.annotation.PathVariable
import io.micronaut.http.annotation.Post
import io.micronaut.http.annotation.QueryValue
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.retry.annotation.Retryable
import io.smileinspector.ams.client.dto.AccountDto
import io.smileinspector.ams.client.dto.PermissionsResponseDto
import io.smileinspector.ams.client.dto.RegionRestrictedAccountsDto
import io.smileinspector.ams.client.dto.RoleListResponseDto
import io.smileinspector.ams.client.dto.UserExistsRequestDto
import io.smileinspector.ams.client.dto.UserExistsResponseDto
import io.smileinspector.ams.client.dto.UsersLimitDto
import java.util.UUID

@Client(id = "cloud-api")
@Retryable(attempts = "3", delay = "100ms")
interface CloudApiClient {
    @Get(value = "/v1/users/current/permissions")
    suspend fun fetchPermissions(@Header(HttpHeaders.AUTHORIZATION) bearer: String): PermissionsResponseDto

    @Retryable(attempts = "3", delay = "100ms", excludes = [HttpClientResponseException::class])
    @Get(value = "/v1/accounts/{accountUid}")
    suspend fun fetchAccount(@PathVariable accountUid: UUID): AccountDto

    @Retryable(attempts = "3", delay = "100ms", excludes = [HttpClientResponseException::class])
    @Get(value = "/v1/accounts/{accountUid}/limits/users")
    suspend fun fetchUsersLimit(@PathVariable accountUid: UUID): UsersLimitDto

    @Get(value = "/v1/accounts/{accountUid}/roles")
    suspend fun fetchAccountRoles(@PathVariable accountUid: UUID, @QueryValue size: Int): RoleListResponseDto

    @Get(value = "/v1/accounts/region-restricted")
    suspend fun getRegionRestrictedAccounts(): RegionRestrictedAccountsDto

    @Post(value = "/v1/users/exists-by-email")
    suspend fun existsByEmail(@Body userExistsRequestDto: UserExistsRequestDto): UserExistsResponseDto
}
