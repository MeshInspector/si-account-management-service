package io.smileinspector.ams.client.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class UsersLimitDto(
    val current: Long,
    val max: Int?,
)
