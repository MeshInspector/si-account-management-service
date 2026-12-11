package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class CreateCognitoConfirmedUserDto(
    val accountUid: String,
    val email: String,
    val password: String
)
