package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class AccountRegionsResponseDto(
    val defaultRegion: String,
    val regions: List<RegionDto>,
    val mirroredRegions: Map<String, String> = emptyMap(),
)

@Serdeable
data class RegionDto(
    val region: String,
    val name: String,
    val isDefault: Boolean,
    val isEnabled: Boolean,
)
