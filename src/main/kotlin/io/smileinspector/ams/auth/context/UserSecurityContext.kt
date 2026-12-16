package io.smileinspector.ams.auth.context

import io.micronaut.security.utils.SecurityService
import io.smileinspector.ams.auth.permission.Permission
import jakarta.inject.Singleton
import java.util.UUID

const val USER_UID_ATTR = "userUid"
const val USER_EMAIL_ATTR = "userEmail"
const val USER_DISABLED_ATTR = "disabled"
const val ACCOUNT_UID_ATTR = "accountUid"
const val ACCOUNT_NAME_ATTR = "accountName"
const val REGION_RESTRICTED_ACCESS_ATTR = "regionRestrictedAccess"

@Singleton
open class UserSecurityContext(private val securityService: SecurityService) {
    open fun getCurrentUserUid(): UUID {
        val authentication = securityService.authentication.orElseThrow {
            IllegalAccessException("User is not authenticated")
        }
        return authentication.attributes[USER_UID_ATTR] as UUID
    }

    open fun getCurrentUserEmail(): String {
        val authentication = securityService.authentication.orElseThrow {
            IllegalAccessException("User is not authenticated")
        }
        return authentication.attributes[USER_EMAIL_ATTR] as String
    }

    open fun getAccountUid(): UUID {
        val authentication = securityService.authentication.orElseThrow {
            IllegalAccessException("User is not authenticated")
        }
        return authentication.attributes[ACCOUNT_UID_ATTR] as UUID
    }

    open fun getAccountName(): String {
        val authentication = securityService.authentication.orElseThrow {
            IllegalAccessException("User is not authenticated")
        }
        return authentication.attributes[ACCOUNT_NAME_ATTR] as String
    }

    open fun hasPermission(permission: String): Boolean {
        val authentication = securityService.authentication.orElseThrow {
            IllegalAccessException("User is not authenticated")
        }
        return authentication.roles.contains(permission)
    }

    open fun isRegionRestricted(): Boolean {
        val authentication = securityService.authentication.orElseThrow {
            IllegalAccessException("User is not authenticated")
        }
        return authentication.attributes[REGION_RESTRICTED_ACCESS_ATTR] == true &&
            authentication.roles.contains(Permission.ROOT_ADMIN)
    }

    open fun hasRootPermission(): Boolean {
        val authentication = securityService.authentication.orElseThrow {
            IllegalAccessException("User is not authenticated")
        }
        return authentication.roles.contains(Permission.ROOT_ADMIN)
    }
}
