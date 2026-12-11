package io.smileinspector.ams.client.dto

import io.micronaut.core.annotation.Introspected
import io.micronaut.serde.annotation.Serdeable
import java.util.UUID

@Serdeable
@Introspected
data class AccountDto(
    val uid: UUID,
    val accountName: String,
    val ownerUid: UUID? = null,
    val disabled: Boolean = false,
    val appName: String,
    val systemAccount: Boolean = false,
    val parentAccountUid: UUID? = null,
)
