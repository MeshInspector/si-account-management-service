package io.smileinspector.ams.controller.external

import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Consumes
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Delete
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.Post
import io.micronaut.http.annotation.Produces
import io.micronaut.http.annotation.Put
import io.micronaut.http.annotation.QueryValue
import io.micronaut.http.annotation.Status
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.smileinspector.ams.annotation.PermissionsAllowed
import io.smileinspector.ams.auth.permission.Permission
import io.smileinspector.ams.dto.ExternalIdpRequestDto
import io.smileinspector.ams.dto.ExternalIdpResponseDto
import io.smileinspector.ams.exception.ObjectNotFoundException
import io.smileinspector.ams.service.ExternalIdpService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import java.util.UUID

@Controller("/v1/external-idp")
@Tag(name = "External Identity Provider")
@OpenAPIGroup("public", "private")
open class ExternalIdpController(
    private val externalIdpService: ExternalIdpService,
) {

    @Post
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.MANAGE_EXTERNAL_IDP)
    @Operation(
        summary = "Create external IdP",
        description = "Create a new OpenID Connect integration for the account. Each account can have only one external IdP."
    )
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    @Status(HttpStatus.CREATED)
    open suspend fun createExternalIdp(
        @Valid @Body request: ExternalIdpRequestDto,
        @QueryValue accountUid: UUID? = null,
    ): ExternalIdpResponseDto {
        return externalIdpService.createExternalIdp(accountUid, request)
    }

    @Put
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.MANAGE_EXTERNAL_IDP)
    @Operation(
        summary = "Update external IdP",
        description = "Update the OpenID Connect integration for the account. Replaces the existing IdP configuration."
    )
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    open suspend fun updateExternalIdp(
        @Valid @Body request: ExternalIdpRequestDto,
        @QueryValue accountUid: UUID? = null,
    ): ExternalIdpResponseDto {
        return externalIdpService.updateExternalIdp(accountUid, request)
    }

    @Delete
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.MANAGE_EXTERNAL_IDP)
    @Operation(
        summary = "Delete external IdP",
        description = "Delete the OpenID Connect integration for the account"
    )
    @Status(HttpStatus.NO_CONTENT)
    @Consumes(MediaType.ALL)
    open suspend fun deleteExternalIdp(
        @QueryValue accountUid: UUID? = null,
    ) {
        externalIdpService.deleteExternalIdp(accountUid)
    }

    @Get
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.MANAGE_EXTERNAL_IDP)
    @Operation(
        summary = "Get external IdP",
        description = "Get the OpenID Connect integration for the account"
    )
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun getExternalIdp(
        @QueryValue accountUid: UUID? = null,
    ): ExternalIdpResponseDto {
        return externalIdpService.getExternalIdp(accountUid)
            ?: throw ObjectNotFoundException("External IdP configuration not found for the account")
    }
}
