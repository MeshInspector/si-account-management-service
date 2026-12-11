package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min

@Serdeable
data class CursorPaginationRequestDto(
    @field:Min(1, message = "Limit must be at least 1")
    @field:Max(100, message = "Limit must not exceed 100")
    val limit: Int = 20,
    
    val cursor: String? = null
)
