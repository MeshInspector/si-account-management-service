package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class AccountKeyResponseDto(
    val accountKey: String,
)
