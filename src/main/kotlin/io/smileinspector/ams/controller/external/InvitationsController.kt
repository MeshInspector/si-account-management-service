package io.smileinspector.ams.controller.external

import io.micronaut.http.HttpResponse
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.*
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.micronaut.security.rules.SecurityRule
import io.smileinspector.ams.dto.CreateInvitationRequestDto
import io.smileinspector.ams.dto.CursorPaginationRequestDto
import io.smileinspector.ams.dto.InvitationListResponseDto
import io.smileinspector.ams.dto.InvitationResponseDto
import io.smileinspector.ams.service.InvitationsService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Property
import io.micronaut.http.HttpStatus
import io.smileinspector.ams.annotation.PermissionsAllowed
import io.smileinspector.ams.auth.permission.Permission
import java.util.UUID

private val logger = KotlinLogging.logger {}

@Controller("/v1/invitations")
@Tag(name = "Invitations")
@OpenAPIGroup("public", "private")
open class InvitationsController(
    private val invitationsService: InvitationsService,
    @Property(name = "application.api-token") private val apiToken: String,
) {

    @Post
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN, Permission.MANAGE_SUB_ACCOUNTS)
    @Operation(summary = "Create a new invitation", description = "Create a new invitation for a user to join the account")
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    @Status(HttpStatus.CREATED)
    open suspend fun createInvitation(
        @Valid @Body createRequest: CreateInvitationRequestDto
    ): HttpResponse<InvitationResponseDto> {
        logger.info { "Creating invitation for email: ${createRequest.email}" }

        val (invite, emailSent) = invitationsService.createInvitation(createRequest)
        return HttpResponse.created(InvitationResponseDto.from(invite, emailSent))
    }

    @Get
    @PermissionsAllowed(
        SecurityRule.IS_ANONYMOUS,
        Permission.ROOT_ADMIN,
        Permission.ACCOUNT_ADMIN,
        Permission.MANAGE_SUB_ACCOUNTS,
    )
    @Operation(summary = "List invitations", description = "Get paginated list of invitations for the account using cursor-based pagination. Supports filtering by email and/or status")
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun listInvitations(
        @QueryValue(defaultValue = "20") limit: Int,
        @QueryValue cursor: String? = null,
        @QueryValue status: String? = null,
        @QueryValue email: String? = null,
        @QueryValue accountUid: UUID? = null,
        @Parameter(hidden = true) @Header("Authorization") authHeader: String? = null,
    ): InvitationListResponseDto {
        val paginationRequest = CursorPaginationRequestDto(
            limit = limit,
            cursor = cursor
        )

        return if (authHeader == "Bearer $apiToken") {
            invitationsService.listInvitations(accountUid, paginationRequest, status, email)
        } else {
            invitationsService.listInvitationsAsCurrentUser(accountUid, paginationRequest, status, email)
        }
    }

    @Get("/{uid}")
    @PermissionsAllowed(SecurityRule.IS_AUTHENTICATED)
    @Operation(summary = "Get invitation", description = "Get invitation by uid. Open to admins of the account and to the invited user")
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun getInvitation(@PathVariable uid: String): InvitationResponseDto {
        return InvitationResponseDto.from(invitationsService.getInvitation(uid))
    }

    @Post("/{uid}/join")
    @PermissionsAllowed(SecurityRule.IS_AUTHENTICATED)
    @Operation(
        summary = "Join an account by invitation",
        description = "Moves the current registered user into the account of the invitation. " +
            "The user loses access to the cases and data of their current account."
    )
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.ALL)
    open suspend fun joinInvitation(@PathVariable uid: String): InvitationResponseDto {
        return InvitationResponseDto.from(invitationsService.joinInvitation(uid))
    }

    @Post("/{uid}/cancel")
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN, Permission.MANAGE_SUB_ACCOUNTS)
    @Operation(summary = "Cancel invite", description = "Cancel a pending invite")
    @Status(HttpStatus.NO_CONTENT)
    @Consumes(MediaType.ALL)
    open suspend fun cancelInvite(@PathVariable uid: String) {
        logger.info { "Cancelling invite: $uid" }

        invitationsService.cancelInvitation(uid)
    }

    @Delete("/{uid}")
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN, Permission.MANAGE_SUB_ACCOUNTS)
    @Operation(summary = "Delete invite", description = "Permanently delete an invitation")
    @Status(HttpStatus.NO_CONTENT)
    @Consumes(MediaType.ALL)
    open suspend fun deleteInvite(@PathVariable uid: String) {
        logger.info { "Deleting invite: $uid" }

        invitationsService.deleteInvitation(uid)
    }
}
