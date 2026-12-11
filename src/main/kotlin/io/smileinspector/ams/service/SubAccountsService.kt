package io.smileinspector.ams.service

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Property
import io.smileinspector.ams.client.AccountsApiClient
import io.smileinspector.ams.client.BillingApiClient
import io.smileinspector.ams.client.CloudApiClient
import io.smileinspector.ams.client.dto.CreateAccountRequestDto
import io.smileinspector.ams.client.dto.UserExistsRequestDto
import io.smileinspector.ams.dto.CreateSubAccountRequestDto
import io.smileinspector.ams.dto.InvitationResponseDto
import io.smileinspector.ams.dto.SubAccountResponseDto
import io.smileinspector.ams.exception.UserByEmailAlreadyExistException
import io.smileinspector.ams.util.normalizeEmail
import jakarta.inject.Singleton
import java.util.UUID

private val logger = KotlinLogging.logger {}

@Singleton
class SubAccountsService(
    private val cloudApiClient: CloudApiClient,
    private val accountsApiClient: AccountsApiClient,
    private val billingApiClient: BillingApiClient,
    private val invitationsService: InvitationsService,
    private val accountRegionService: AccountRegionService,
    @param:Property(name = "application.api-token") private val apiToken: String,
) {

    suspend fun createSubAccount(request: CreateSubAccountRequestDto): SubAccountResponseDto {
        val emails = request.emails.map { it.normalizeEmail() }.distinct()
        val existingEmails = emails.filter { cloudApiClient.existsByEmail(UserExistsRequestDto(it)).exists }
        if (existingEmails.isNotEmpty()) {
            throw UserByEmailAlreadyExistException("Users with emails ${existingEmails.joinToString()} already exist")
        }

        accountRegionService.checkSubAccountRegions(request.defaultRegion, request.enabledRegions)

        val account = accountsApiClient.createAccount(
            CreateAccountRequestDto(accountName = request.accountName.trim(), appName = SUB_ACCOUNT_APP_NAME)
        )
        logger.info { "Created sub-account ${account.uid} (${account.accountName})" }

        val billingProfileCreated = createEmptyBillingProfile(account.uid)
        val accountRegion = accountRegionService.createSubAccountRegion(account.uid, request.defaultRegion, request.enabledRegions)
        val roleUids = findInvitationRoleUids(account.uid)

        val invitations = emails.map { email ->
            val (invitation, emailSent) = invitationsService.sendInvitation(
                email = email,
                invitedToAccountUid = account.uid,
                accountName = account.accountName,
                roleUids = roleUids,
                redirectTo = request.redirectTo,
            )
            InvitationResponseDto.from(invitation, emailSent)
        }

        return SubAccountResponseDto(
            accountUid = account.uid,
            accountName = account.accountName,
            billingProfileCreated = billingProfileCreated,
            defaultRegion = accountRegion?.defaultRegion,
            enabledRegions = accountRegion?.enabledRegions?.toList(),
            invitations = invitations,
        )
    }

    private suspend fun createEmptyBillingProfile(accountUid: UUID): Boolean =
        try {
            billingApiClient.createProfile(accountUid, initialGrant = false, bearer = "Bearer $apiToken")
            true
        } catch (e: Exception) {
            logger.error(e) { "Failed to create billing profile for sub-account $accountUid" }
            false
        }

    private suspend fun findInvitationRoleUids(accountUid: UUID): List<String> {
        val rolesByName = cloudApiClient.fetchAccountRoles(accountUid, size = ROLES_PAGE_SIZE).items
            .filter { !it.disabled }
            .associateBy { it.name }
        val missingRoles = INVITATION_ROLE_NAMES.filter { it !in rolesByName }
        if (missingRoles.isNotEmpty()) {
            logger.warn { "Sub-account $accountUid has no roles $missingRoles, invitations are sent without them" }
        }
        return INVITATION_ROLE_NAMES.mapNotNull { rolesByName[it]?.uid?.toString() }
    }

    companion object {
        const val SUB_ACCOUNT_APP_NAME = "SMILEINSPECTOR"
        const val ROLES_PAGE_SIZE = 100
        val INVITATION_ROLE_NAMES = listOf("Account Administrator", "Account Owner", "Technician")
    }
}
