package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank

@Serdeable
data class CreateInvitationRequestDto(
    @field:NotBlank(message = "Email is required")
    @field:Email(message = "Invalid email format")
    val email: String,

    val accountUid: String? = null,

    val shouldResend: Boolean = false,

    val roleUids: List<String>? = null,

    val redirectTo: String? = null,
)
