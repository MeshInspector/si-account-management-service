package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable
import io.smileinspector.ams.entity.Invitation

@Serdeable
data class InvitationResponseDto(
    val uid: String,
    val accountUid: String,
    val email: String,
    val status: String,
    val createdAt: String,
    val expiresAt: String,
    val acceptedAt: String? = null,
    val invitedByUid: String,
    val accountName: String? = null,
    val roleUids: List<String> = emptyList(),
    val redirectTo: String? = null,
    val emailSent: Boolean? = null
) {
    companion object {
        fun from(invitation: Invitation, emailSent: Boolean? = null): InvitationResponseDto {
            return InvitationResponseDto(
                uid = invitation.uid,
                accountUid = invitation.accountUid,
                email = invitation.email,
                status = invitation.status.value,
                createdAt = invitation.createdAt,
                expiresAt = invitation.expiresAt,
                acceptedAt = invitation.acceptedAt,
                invitedByUid = invitation.invitedByUid,
                accountName = invitation.accountName,
                roleUids = invitation.roleUids,
                redirectTo = invitation.redirectTo,
                emailSent = emailSent
            )
        }
    }
}
