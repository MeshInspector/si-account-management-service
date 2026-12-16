package io.smileinspector.ams.client.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import java.util.UUID

@Serdeable
@Introspected
data class RegionRestrictedAccountsDto(
    val accountUids: List<UUID>? = null,
)
