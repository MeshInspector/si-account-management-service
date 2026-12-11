package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class InvitationListResponseDto(
    val items: List<InvitationResponseDto>,
    val nextCursor: String? = null,
    val hasMore: Boolean = false
)
