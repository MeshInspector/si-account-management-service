package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable
import jakarta.validation.constraints.NotBlank

@Serdeable
data class UpdateAccountRegionsRequestDto(
    @field:NotBlank(message = "Default region is required")
    val defaultRegion: String,

    val enabledRegions: Set<String>? = null,
)
