package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable
import jakarta.validation.constraints.NotBlank

@Serdeable
data class AcceptInvitationRequestDto(
    @field:NotBlank(message = "Password must not be empty")
    val password: String
)
