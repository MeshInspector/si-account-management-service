package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable
import java.util.UUID

@Serdeable
data class SubAccountResponseDto(
    val accountUid: UUID,
    val accountName: String,
    val billingProfileCreated: Boolean,
    val defaultRegion: String?,
    val enabledRegions: List<String>?,
    val invitations: List<InvitationResponseDto>,
)
