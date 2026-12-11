package io.smileinspector.ams.client

import io.micronaut.http.HttpHeaders
import io.micronaut.http.annotation.Header
import io.micronaut.http.annotation.PathVariable
import io.micronaut.http.annotation.Post
import io.micronaut.http.annotation.QueryValue
import io.micronaut.http.client.annotation.Client
import io.micronaut.retry.annotation.Retryable
import java.util.UUID

@Client(id = "billing-api")
@Retryable(attempts = "3", delay = "100ms")
interface BillingApiClient {
    @Post(value = "/v1/billing/profile/{accountUid}")
    suspend fun createProfile(
        @PathVariable accountUid: UUID,
        @QueryValue initialGrant: Boolean,
        @Header(HttpHeaders.AUTHORIZATION) bearer: String,
    )
}
