package io.smileinspector.ams.client

import io.micronaut.http.HttpHeaders
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Header
import io.micronaut.http.annotation.PathVariable
import io.micronaut.http.annotation.Put
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.retry.annotation.Retryable
import io.smileinspector.ams.client.dto.MoveUserToAccountRequestDto
import java.util.UUID

// A separate client id: "cloud-api" propagates the caller's token, these calls need the api token
@Client(id = "users-api")
@Retryable(attempts = "3", delay = "100ms", excludes = [HttpClientResponseException::class])
interface UsersApiClient {
    @Put(value = "/v1/users/{userUid}/account")
    suspend fun moveUserToAccount(
        @PathVariable userUid: UUID,
        @Body request: MoveUserToAccountRequestDto,
        @Header(HttpHeaders.AUTHORIZATION) bearer: String,
    )
}
