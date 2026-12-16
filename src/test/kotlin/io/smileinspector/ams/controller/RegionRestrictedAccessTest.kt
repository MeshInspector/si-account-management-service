package io.smileinspector.ams.controller

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.MutableHttpRequest
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.smileinspector.ams.auth.context.UserSecurityContext
import io.smileinspector.ams.auth.permission.Permission
import io.smileinspector.ams.client.CloudApiClient
import io.smileinspector.ams.client.dto.RegionRestrictedAccountsDto
import io.smileinspector.ams.dto.CreateInvitationRequestDto
import io.smileinspector.ams.dto.ExternalIdpProviderSwitchDto
import io.smileinspector.ams.entity.AccountKeyConfig
import io.smileinspector.ams.entity.ExternalIdpProvider
import io.smileinspector.ams.region.RegionRestrictedAccountsProvider
import io.smileinspector.ams.repository.AccountKeyConfigRepository
import java.util.UUID

@MicronautTest
class RegionRestrictedAccessTest(
    @Client("/") private val client: HttpClient,
    private val userSecurityContext: UserSecurityContext,
    private val cloudApiClient: CloudApiClient,
    private val accountKeyConfigRepository: AccountKeyConfigRepository,
    private val regionRestrictedAccountsProvider: RegionRestrictedAccountsProvider,
) : StringSpec() {

    private val ownAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val usAccountUid = UUID.fromString("00000000-0000-0000-0000-0000000000a5")
    private val otherAccountUid = UUID.fromString("00000000-0000-0000-0000-0000000000b7")

    private fun statusOf(request: MutableHttpRequest<*>): HttpStatus =
        try {
            client.toBlocking().exchange(request, String::class.java).status
        } catch (e: HttpClientResponseException) {
            e.status
        }

    private fun authenticateAsRoot(regionRestricted: Boolean) {
        every { userSecurityContext.getCurrentUserUid() } returns UUID.fromString("00000000-0000-0000-0000-000000000001")
        every { userSecurityContext.getCurrentUserEmail() } returns "staff@example.com"
        every { userSecurityContext.getAccountUid() } returns ownAccountUid
        every { userSecurityContext.hasRootPermission() } returns true
        every { userSecurityContext.hasPermission(any()) } answers { firstArg<String>() == Permission.ROOT_ADMIN }
        every { userSecurityContext.isRegionRestricted() } returns regionRestricted
    }

    init {
        beforeTest {
            clearAllMocks(answers = false, recordedCalls = true)
            regionRestrictedAccountsProvider.invalidateAll()
            coEvery { cloudApiClient.getRegionRestrictedAccounts() } returns
                RegionRestrictedAccountsDto(listOf(usAccountUid, ownAccountUid))
            coEvery { accountKeyConfigRepository.findByAccountUid(any()) } answers {
                AccountKeyConfig.create(accountKey = "key-${firstArg<UUID>()}", accountUid = firstArg())
            }
            authenticateAsRoot(regionRestricted = true)
        }

        afterTest {
            every { userSecurityContext.isRegionRestricted() } returns false
            regionRestrictedAccountsProvider.invalidateAll()
        }

        "restricted root admin is denied everything of a restricted account" {
            statusOf(HttpRequest.GET<Any>("/v1/account-keys/$usAccountUid")) shouldBe HttpStatus.FORBIDDEN
            statusOf(HttpRequest.GET<Any>("/v1/account-regions/$usAccountUid")) shouldBe HttpStatus.FORBIDDEN
            statusOf(HttpRequest.GET<Any>("/v1/invitations?accountUid=$usAccountUid")) shouldBe HttpStatus.FORBIDDEN
            statusOf(
                HttpRequest.POST("/v1/invitations", CreateInvitationRequestDto(email = "new@example.com", accountUid = usAccountUid.toString()))
            ) shouldBe HttpStatus.FORBIDDEN
            statusOf(HttpRequest.GET<Any>("/v1/external-idp?accountUid=$usAccountUid")) shouldBe HttpStatus.FORBIDDEN
            statusOf(
                HttpRequest.PUT("/v1/external-idp/provider?accountUid=$usAccountUid", ExternalIdpProviderSwitchDto(ExternalIdpProvider.KEYCLOAK))
            ) shouldBe HttpStatus.FORBIDDEN
        }

        "restricted root admin keeps root access to other accounts and to its own account" {
            statusOf(HttpRequest.GET<Any>("/v1/account-keys/$otherAccountUid")) shouldBe HttpStatus.OK
            statusOf(HttpRequest.GET<Any>("/v1/account-keys/$ownAccountUid")) shouldBe HttpStatus.OK
        }

        "restricted root admin is denied when the restricted accounts cannot be loaded" {
            coEvery { cloudApiClient.getRegionRestrictedAccounts() } throws IllegalStateException("UMS down")

            statusOf(HttpRequest.GET<Any>("/v1/account-keys/$otherAccountUid")) shouldBe HttpStatus.FORBIDDEN
        }

        "unrestricted root admin reaches restricted accounts without asking for them" {
            authenticateAsRoot(regionRestricted = false)

            statusOf(HttpRequest.GET<Any>("/v1/account-keys/$usAccountUid")) shouldBe HttpStatus.OK
            coVerify(exactly = 0) { cloudApiClient.getRegionRestrictedAccounts() }
        }
    }
}
