package io.smileinspector.ams.config

import io.micronaut.openapi.annotation.OpenAPIGroupInfo
import io.swagger.v3.oas.annotations.OpenAPIDefinition
import io.swagger.v3.oas.annotations.enums.SecuritySchemeIn
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType
import io.swagger.v3.oas.annotations.info.Info
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.security.SecurityScheme
import io.swagger.v3.oas.annotations.tags.Tag

@OpenAPIDefinition(
    info = Info(
        title = "Account Management API",
        version = "1.0.0",
        description = "The Account Management API provides endpoints for account-level access and identity workflows in SmileInspector. It supports invitation management, external identity provider configuration, and account key retrieval for integrations that need to manage user onboarding and authentication at the account level."
    ),
    security = [SecurityRequirement(name = "BearerAuth")]
)
@SecurityScheme(
    name = "BearerAuth",
    type = SecuritySchemeType.HTTP,
    scheme = "bearer",
    bearerFormat = "JWT",
    `in` = SecuritySchemeIn.HEADER
)
@OpenAPIGroupInfo(
    names = ["public"],
    info = OpenAPIDefinition(
        info = Info(
            title = "Account Management API",
            version = "1.0.0",
            description = "The Account Management API provides endpoints for account-level access and identity workflows in SmileInspector. It supports invitation management, external identity provider configuration, and account key retrieval for integrations that need to manage user onboarding and authentication at the account level."
        ),
        security = [SecurityRequirement(name = "BearerAuth")],
        tags = [
            Tag(name = "Invitations", description = "User invitation management"),
            Tag(name = "External Identity Provider", description = "External Identity Provider integration")
        ]
    )
)
@OpenAPIGroupInfo(
    names = ["private"],
    info = OpenAPIDefinition(
        info = Info(
            title = "Account Management API (Private)",
            version = "1.0.0",
            description = "The Account Management API provides endpoints for account-level access and identity workflows in SmileInspector. It supports invitation management, external identity provider configuration, and account key retrieval for integrations that need to manage user onboarding and authentication at the account level."
        ),
        security = [SecurityRequirement(name = "BearerAuth")],
        tags = [
            Tag(name = "Invitations", description = "User invitation management"),
            Tag(name = "External Identity Provider", description = "External Identity Provider integration")
        ]
    )
)
class OpenApiConfig
