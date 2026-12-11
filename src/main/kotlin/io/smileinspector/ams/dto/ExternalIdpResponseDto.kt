package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable
import io.smileinspector.ams.entity.ExternalIdpProvider
import java.util.UUID

@Serdeable
data class ExternalIdpResponseDto(
    val accountUid: UUID,
    val clientId: String,
    val clientSecret: String?,
    val userInfoUrl: String?,
    val identityProvider: String,
    val issuerUrl: String,
    val authorizeUrl: String,
    val tokenUrl: String,
    val jwksUri: String,
    val callbackUrls: List<String>,
    val logoutUrls: List<String>,
    val scopes: List<String>,
    val attributeMappings: Map<String, String>,
    val provider: String = ExternalIdpProvider.COGNITO.name,
)
