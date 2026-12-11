package io.smileinspector.ams.client.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import java.util.UUID

@Serdeable
@Introspected
data class RoleDto(
    val uid: UUID,
    val name: String,
    val disabled: Boolean = false,
)

@Serdeable
@Introspected
data class RoleListResponseDto(
    val items: List<RoleDto> = emptyList(),
)
