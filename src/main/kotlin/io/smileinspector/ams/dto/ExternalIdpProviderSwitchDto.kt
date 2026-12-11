package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable
import io.smileinspector.ams.entity.ExternalIdpProvider

@Serdeable
data class ExternalIdpProviderSwitchDto(
    val provider: ExternalIdpProvider,
)
