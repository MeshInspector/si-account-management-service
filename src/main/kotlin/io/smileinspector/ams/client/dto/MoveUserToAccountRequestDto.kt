package io.smileinspector.ams.client.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class MoveUserToAccountRequestDto(
    val accountUid: String,
    val roleUids: List<String>,
)
