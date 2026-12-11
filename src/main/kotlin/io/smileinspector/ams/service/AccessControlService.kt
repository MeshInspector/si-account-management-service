package io.smileinspector.ams.service

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.smileinspector.ams.auth.context.UserSecurityContext
import io.smileinspector.ams.auth.permission.Permission
import io.smileinspector.ams.client.CloudApiClient
import io.smileinspector.ams.client.dto.AccountDto
import io.smileinspector.ams.entity.Invitation
import io.smileinspector.ams.entity.InvitationStatus
import jakarta.inject.Singleton
import java.util.UUID

private val logger = KotlinLogging.logger {}

@Singleton
open class AccessControlService(
    private val userSecurityContext: UserSecurityContext,
    private val cloudApiClient: CloudApiClient,
) {

    open suspend fun canManageInvitations(accountUid: UUID): Boolean =
        canManageAccount(accountUid) || findManageableSubAccount(accountUid) != null

    open suspend fun canManageAccountRegions(accountUid: UUID): Boolean =
        userSecurityContext.hasRootPermission() ||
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

    open fun canManageExternalIdp(accountUid: UUID): Boolean {
        val currentAccountUid = userSecurityContext.getAccountUid()
        val hasManageIdpPermission = userSecurityContext.hasPermission(Permission.MANAGE_EXTERNAL_IDP)
        val hasRootPermission = userSecurityContext.hasRootPermission()
        return (currentAccountUid == accountUid && hasManageIdpPermission) || hasRootPermission
    }

    open fun canManageAccount(accountUid: UUID): Boolean {
        val currentAccountUid = userSecurityContext.getAccountUid()
        val hasRootPermission = userSecurityContext.hasRootPermission()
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
