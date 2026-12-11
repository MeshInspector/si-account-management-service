package io.smileinspector.ams.controller.external

import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Consumes
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.PathVariable
import io.micronaut.http.annotation.Produces
import io.micronaut.http.annotation.Put
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.micronaut.security.rules.SecurityRule
import io.smileinspector.ams.annotation.PermissionsAllowed
import io.smileinspector.ams.auth.context.UserSecurityContext
import io.smileinspector.ams.auth.permission.Permission
import io.smileinspector.ams.dto.AccountRegionsResponseDto
import io.smileinspector.ams.dto.UpdateAccountRegionsRequestDto
import io.smileinspector.ams.service.AccessControlService
import io.smileinspector.ams.service.AccountRegionService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import java.util.UUID

@Controller("/v1/account-regions")
@Tag(name = "Account Regions")
@OpenAPIGroup("public", "private")
open class AccountRegionController(
    private val accountRegionService: AccountRegionService,
    private val accessControlService: AccessControlService,
    private val userSecurityContext: UserSecurityContext,
) {

    @Get("/current")
    @PermissionsAllowed(SecurityRule.IS_AUTHENTICATED)
    @Operation(
        summary = "Get regions of the current account",
        description = "Get the storage regions available to the current user's account, its default region and " +
            "the mirror domain of each mirrored region. Open to any authenticated caller, patient tokens included, " +
            "since every service handing out file links reads the mirrors with the caller's token"
    )
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun getCurrentAccountRegions(): AccountRegionsResponseDto {
        return accountRegionService.getAccountRegions(userSecurityContext.getAccountUid())
    }

    @Put("/current")
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.MANAGE_REGIONS)
    @Operation(
        summary = "Update regions of the current account",
        description = "Set the default storage region for new cases and the regions offered when creating a case " +
            "for the current user's account. Existing cases are not moved."
    )
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    open suspend fun updateCurrentAccountRegions(
        @Valid @Body request: UpdateAccountRegionsRequestDto,
    ): AccountRegionsResponseDto {
        checkAccess(userSecurityContext.getAccountUid())
        return accountRegionService.updateAccountRegions(userSecurityContext.getAccountUid(), request)
    }

    @Get("/{accountUid}")
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.ACCOUNT_ADMIN, Permission.MANAGE_SUB_ACCOUNTS)
    @Operation(
        summary = "Get regions of an account",
        description = "Get the storage regions available to the account or its direct sub-account and its default region"
    )
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun getAccountRegions(@PathVariable accountUid: UUID): AccountRegionsResponseDto {
        checkAccess(accountUid)
        return accountRegionService.getAccountRegions(accountUid)
    }

    @Put("/{accountUid}")
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.MANAGE_REGIONS)
    @Operation(
        summary = "Update regions of an account",
        description = "Set the default storage region for new cases and the regions offered when creating a case " +
            "for the account or its direct sub-account. " +
            "A parent account can pass its own hidden regions to a sub-account. Existing cases are not moved."
    )
    @Produces(MediaType.APPLICATION_JSON)
    @Consumes(MediaType.APPLICATION_JSON)
    open suspend fun updateAccountRegions(
        @PathVariable accountUid: UUID,
        @Valid @Body request: UpdateAccountRegionsRequestDto,
    ): AccountRegionsResponseDto {
        checkAccess(accountUid)
        return accountRegionService.updateAccountRegions(accountUid, request)
    }

    private suspend fun checkAccess(accountUid: UUID) {
        if (!accessControlService.canManageAccountRegions(accountUid)) {
            throw IllegalAccessException("Insufficient permissions to manage regions of account $accountUid")
        }
    }
}
