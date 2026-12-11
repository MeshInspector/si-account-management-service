package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size

@Serdeable
data class CreateSubAccountRequestDto(
    @field:NotBlank(message = "Account name is required")
    val accountName: String,

    @field:NotEmpty(message = "At least one email is required")
    @field:Size(max = 10, message = "At most 10 emails can be invited at once")
    val emails: List<@NotBlank @Email(message = "Invalid email format") String>,

    val redirectTo: String? = null,

    val defaultRegion: String? = null,

    val enabledRegions: List<String>? = null,
)
