package io.smileinspector.ams.client.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class CreateAccountRequestDto(
    val accountName: String,
    val appName: String,
)
