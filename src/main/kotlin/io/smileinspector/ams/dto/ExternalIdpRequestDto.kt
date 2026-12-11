package io.smileinspector.ams.dto

import io.micronaut.serde.annotation.Serdeable
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty

@Serdeable
data class ExternalIdpRequestDto(
    @field:NotBlank(message = "Issuer URL is required")
    val issuerUrl: String,

    @field:NotBlank(message = "Authorize URL is required")
    val authorizeUrl: String,

    @field:NotBlank(message = "Token URL is required")
    val tokenUrl: String,

    @field:NotBlank(message = "JWKS URI is required")
    val jwksUri: String,

    @field:NotBlank(message = "Client ID is required")
    val clientId: String,

    val clientSecret: String? = null,

    val userInfoUrl: String? = null,

    @field:NotEmpty(message = "At least one callback URL is required")
    val callbackUrls: List<String>,

    val logoutUrls: List<String> = emptyList(),

    val scopes: List<String> = listOf("openid", "email", "profile"),

    val attributeMappings: Map<String, String> = emptyMap(),
)
