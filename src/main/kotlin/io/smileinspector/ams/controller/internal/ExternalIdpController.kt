package io.smileinspector.ams.controller.internal

import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Consumes
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Produces
import io.micronaut.http.annotation.Put
import io.micronaut.http.annotation.QueryValue
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.smileinspector.ams.annotation.PermissionsAllowed
import io.smileinspector.ams.auth.permission.Permission
import io.smileinspector.ams.dto.ExternalIdpProviderSwitchDto
import io.smileinspector.ams.dto.ExternalIdpResponseDto
import io.smileinspector.ams.service.ExternalIdpService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID

@Controller("/v1/external-idp")
@Tag(name = "External Identity Provider")
@OpenAPIGroup("private")
open class ExternalIdpController(
    private val externalIdpService: ExternalIdpService,
) {

    @Put("/provider")
    @PermissionsAllowed(Permission.ROOT_ADMIN)
    @Operation(
        summary = "Switch the external IdP provider",
        description = "Route the account's external IdP through Cognito or Keycloak. Switching to Keycloak copies " +
            "the Cognito configuration there on first use; both copies are kept so the switch can be reverted."
    )
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    open suspend fun switchProvider(
        @Body request: ExternalIdpProviderSwitchDto,
        @QueryValue accountUid: UUID,
    ): ExternalIdpResponseDto {
        return externalIdpService.switchProvider(accountUid, request.provider)
    }
}
