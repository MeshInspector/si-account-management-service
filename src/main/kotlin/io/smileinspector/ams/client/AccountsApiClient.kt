package io.smileinspector.ams.client

import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Post
import io.micronaut.http.client.annotation.Client
import io.smileinspector.ams.client.dto.AccountDto
import io.smileinspector.ams.client.dto.CreateAccountRequestDto

@Client(id = "cloud-api")
interface AccountsApiClient {
    @Post(value = "/v1/accounts/")
    suspend fun createAccount(@Body request: CreateAccountRequestDto): AccountDto
}
