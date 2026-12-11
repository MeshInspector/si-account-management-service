package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank

@Serdeable
data class SendEmailDto(
    @field:NotBlank(message = "Email recipient cannot be blank")
    @field:Email(message = "Invalid email format")
    val to: String,

    @field:NotBlank(message = "Email subject cannot be blank")
    val subject: String,

    @field:NotBlank(message = "Template name cannot be blank")
    val templateName: String,

    val templateParams: Map<String, String>,
)
