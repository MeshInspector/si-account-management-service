package io.smileinspector.ams.controller.internal

import io.micronaut.http.HttpResponse
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.*
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.micronaut.security.rules.SecurityRule
import io.smileinspector.ams.dto.InvitationResponseDto
import io.smileinspector.ams.service.InvitationsService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Property
import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType.APPLICATION_JSON
import io.smileinspector.ams.annotation.PermissionsAllowed
import io.smileinspector.ams.auth.permission.Permission

private val logger = KotlinLogging.logger {}

@Controller("/v1/invitations")
@Tag(name = "Invitations")
@OpenAPIGroup("private")
open class InvitationsController(
    private val invitationsService: InvitationsService,
    @Property(name = "application.api-token") private val apiToken: String,
) {

    @Post("/{uid}/accept")
    @PermissionsAllowed(SecurityRule.IS_ANONYMOUS)
    @Operation(summary = "Accept invite", description = "Accept an invite to join the account")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    open suspend fun acceptInvite(
        @Header("Authorization") authHeader: String? = null,
        @PathVariable uid: String
    ): HttpResponse<InvitationResponseDto> {
        if (authHeader != "Bearer $apiToken") {
            return HttpResponse.unauthorized()
        }

        logger.info { "Accepting invite: $uid" }

        val invite = invitationsService.acceptInvitation(uid)
        return HttpResponse.ok(InvitationResponseDto.from(invite))
    }

    /**
     * Temporary API to test error logging in production. Not intended to be used in production or called by any client.
     */
    @Produces(APPLICATION_JSON)
    @Get("/exception")
    @Status(HttpStatus.OK)
    @PermissionsAllowed(Permission.ROOT_ADMIN)
    open suspend fun logError() {
        logger.error (RuntimeException("Test exception for logging")) { "This is a test error log" }
    }
}
