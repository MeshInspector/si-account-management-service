package io.smileinspector.ams.service

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.smileinspector.ams.auth.context.UserSecurityContext
import io.smileinspector.ams.auth.permission.Permission
import io.smileinspector.ams.client.CloudApiClient
import io.smileinspector.ams.client.dto.AccountDto
import io.smileinspector.ams.entity.Invitation
import io.smileinspector.ams.entity.InvitationStatus
import io.smileinspector.ams.region.RegionRestrictedAccountsProvider
import jakarta.inject.Singleton
import kotlinx.coroutines.CancellationException
import java.util.UUID

private val logger = KotlinLogging.logger {}

@Singleton
open class AccessControlService(
    private val userSecurityContext: UserSecurityContext,
    private val cloudApiClient: CloudApiClient,
    private val regionRestrictedAccountsProvider: RegionRestrictedAccountsProvider,
) {

    open suspend fun canAccessAccountRegion(accountUid: UUID): Boolean {
        if (!userSecurityContext.isRegionRestricted()) return true
        if (accountUid == userSecurityContext.getAccountUid()) return true
        val restrictedAccountUids = try {
            regionRestrictedAccountsProvider.get()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Region restricted accounts are unavailable, denying access" }
            throw IllegalAccessException("Account regions cannot be verified")
        }
        return accountUid !in restrictedAccountUids
    }

    open suspend fun ensureAccountRegionAccessible(accountUid: UUID) {
        if (!canAccessAccountRegion(accountUid)) {
            logger.warn { "Region restricted user ${userSecurityContext.getCurrentUserUid()} attempted to access account $accountUid" }
            throw IllegalAccessException("Access to account $accountUid is restricted by region")
        }
    }

    private suspend fun hasRootAccessTo(accountUid: UUID): Boolean =
        userSecurityContext.hasRootPermission() && canAccessAccountRegion(accountUid)

    open suspend fun canManageInvitations(accountUid: UUID): Boolean =
        canManageAccount(accountUid) || findManageableSubAccount(accountUid) != null

    open suspend fun canManageAccountRegions(accountUid: UUID): Boolean =
        hasRootAccessTo(accountUid) ||
            userSecurityContext.hasPermission(Permission.MANAGE_REGIONS) &&
            (canManageAccount(accountUid) || findManageableSubAccount(accountUid) != null)

    open suspend fun findManageableSubAccount(accountUid: UUID): AccountDto? {
        if (!userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS)) return null

        val account = try {
            cloudApiClient.fetchAccount(accountUid)
        } catch (e: HttpClientResponseException) {
            logger.info { "UMS refused account $accountUid to the caller: ${e.status}" }
            return null
        }
        return account.takeIf { it.parentAccountUid == userSecurityContext.getAccountUid() }
    }

    open suspend fun canManageExternalIdp(accountUid: UUID): Boolean {
        val currentAccountUid = userSecurityContext.getAccountUid()
        val hasManageIdpPermission = userSecurityContext.hasPermission(Permission.MANAGE_EXTERNAL_IDP)
        val hasRootPermission = hasRootAccessTo(accountUid)
        return (currentAccountUid == accountUid && hasManageIdpPermission) || hasRootPermission
    }

    open suspend fun canManageAccount(accountUid: UUID): Boolean {
        val currentAccountUid = userSecurityContext.getAccountUid()
        val hasRootPermission = hasRootAccessTo(accountUid)
        val hasAccountAdminPermission = userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN)

        return when {
            hasRootPermission -> true
            accountUid == currentAccountUid && hasAccountAdminPermission -> true
            else -> false
        }
    }

    // Temporarily not used until anonymous can read the invitation
    open fun canReadInvitation(invitation: Invitation): Boolean {
        // anyone can read an invitation so return null if user is not authorized
        val currentAccountUid = try { userSecurityContext.getAccountUid() } catch (e: Exception) { null }
        val hasRootPermission = try { userSecurityContext.hasRootPermission() } catch (e: Exception) { false }
        val hasAccountAdminPermission = try { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } catch (e: Exception) { false }

        val isInvitationPending = invitation.status == InvitationStatus.PENDING
        val isAccountAdmin = UUID.fromString(invitation.accountUid) == currentAccountUid && hasAccountAdminPermission

        return when {
            isInvitationPending -> true
            hasRootPermission -> true
            isAccountAdmin -> true
            else -> false
        }
    }
}
