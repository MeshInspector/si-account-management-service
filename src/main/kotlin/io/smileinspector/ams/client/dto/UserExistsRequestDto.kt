package io.smileinspector.ams.client.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class UserExistsRequestDto(
    val email: String
)
