package io.smileinspector.ams.controller.external

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.http.HttpResponse
import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Consumes
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Post
import io.micronaut.http.annotation.Produces
import io.micronaut.http.annotation.Status
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.smileinspector.ams.annotation.PermissionsAllowed
import io.smileinspector.ams.auth.permission.Permission
import io.smileinspector.ams.dto.CreateSubAccountRequestDto
import io.smileinspector.ams.dto.SubAccountResponseDto
import io.smileinspector.ams.service.SubAccountsService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid

private val logger = KotlinLogging.logger {}

@Controller("/v1/sub-accounts")
@Tag(name = "Sub-Accounts")
@OpenAPIGroup("public", "private")
open class SubAccountsController(
    private val subAccountsService: SubAccountsService,
) {

    @Post
    @PermissionsAllowed(Permission.MANAGE_SUB_ACCOUNTS)
    @Operation(
        summary = "Onboard a new client",
        description = "Creates a sub-account of the caller's account owned by the caller, creates its billing profile " +
            "with a zero balance and invites every email as Account Administrator, Account Owner and Technician. " +
            "Nothing is created when any email already belongs to a user (409).",
    )
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Status(HttpStatus.CREATED)
    open suspend fun createSubAccount(
        @Valid @Body request: CreateSubAccountRequestDto,
    ): HttpResponse<SubAccountResponseDto> {
        logger.info { "Onboarding sub-account ${request.accountName} with ${request.emails.size} invitations" }
        return HttpResponse.created(subAccountsService.createSubAccount(request))
    }
}
