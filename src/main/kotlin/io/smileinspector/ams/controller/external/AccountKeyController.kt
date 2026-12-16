package io.smileinspector.ams.controller.external

import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.PathVariable
import io.micronaut.http.annotation.Produces
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.smileinspector.ams.annotation.PermissionsAllowed
import io.smileinspector.ams.auth.context.UserSecurityContext
import io.smileinspector.ams.auth.permission.Permission
import io.smileinspector.ams.dto.AccountKeyResponseDto
import io.smileinspector.ams.exception.ObjectNotFoundException
import io.smileinspector.ams.repository.AccountKeyConfigRepository
import io.smileinspector.ams.service.AccessControlService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID

@Controller("/v1/account-keys")
@Tag(name = "Account Keys")
@OpenAPIGroup("public", "private")
open class AccountKeyController(
    private val accountKeyConfigRepository: AccountKeyConfigRepository,
    private val userSecurityContext: UserSecurityContext,
    private val accessControlService: AccessControlService,
) {

    @Get
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.MANAGE_EXTERNAL_IDP)
    @Operation(
        summary = "Get account key",
        description = "Get the account key for the current user's account. Used as a public identifier for frontend integrations."
    )
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun getAccountKey(): AccountKeyResponseDto {
        return findAccountKey(userSecurityContext.getAccountUid())
    }

    @Get("/{accountUid}")
    @PermissionsAllowed(Permission.ROOT_ADMIN)
    @OpenAPIGroup(exclude = ["public"])
    @Operation(
        summary = "Get account key of an account",
        description = "Get the account key of any account. Root admins only."
    )
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun getAccountKeyOfAccount(@PathVariable accountUid: UUID): AccountKeyResponseDto {
        accessControlService.ensureAccountRegionAccessible(accountUid)
        return findAccountKey(accountUid)
    }

    private suspend fun findAccountKey(accountUid: UUID): AccountKeyResponseDto {
        val config = accountKeyConfigRepository.findByAccountUid(accountUid)
            ?: throw ObjectNotFoundException("Account key not found for account: $accountUid")

        return AccountKeyResponseDto(accountKey = config.accountKey)
    }
}
