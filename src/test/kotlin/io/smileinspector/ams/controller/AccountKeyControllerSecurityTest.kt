package io.smileinspector.ams.controller

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.micronaut.context.annotation.Property
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.coEvery
import io.smileinspector.ams.auth.permission.Permission
import io.smileinspector.ams.client.CloudApiClient
import io.smileinspector.ams.client.dto.PermissionsResponseDto
import io.smileinspector.ams.dto.AccountKeyResponseDto
import io.smileinspector.ams.entity.AccountKeyConfig
import io.smileinspector.ams.repository.AccountKeyConfigRepository
import java.util.UUID

@MicronautTest
@Property(name = "micronaut.security.enabled", value = "true")
class AccountKeyControllerSecurityTest(
    @Client("/") private val client: HttpClient,
    private val cloudApiClient: CloudApiClient,
    private val accountKeyConfigRepository: AccountKeyConfigRepository,
) : StringSpec() {

    private val otherAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000003")

    private fun givenPermissions(vararg codes: String) {
        coEvery { cloudApiClient.fetchPermissions(any()) } returns PermissionsResponseDto(
            userUid = UUID.randomUUID(),
            userEmail = "user@example.com",
            disabled = false,
            username = "user",
            accountUid = UUID.randomUUID(),
            accountName = "Account",
            permissions = codes.map { PermissionsResponseDto.Permission(UUID.randomUUID(), it) },
        )
    }

    private fun getKeyOfOtherAccount(): HttpStatus {
        val request = HttpRequest.GET<Any>("/v1/account-keys/$otherAccountUid").bearerAuth("token")
        return try {
            client.toBlocking().exchange(request, AccountKeyResponseDto::class.java).status
        } catch (e: HttpClientResponseException) {
            e.status
        }
    }

    init {
        beforeTest {
            coEvery { accountKeyConfigRepository.findByAccountUid(otherAccountUid) } returns AccountKeyConfig.create(
                accountKey = "other-account-key",
                accountUid = otherAccountUid,
            )
        }

        "GET /v1/account-keys/{accountUid} should allow a root admin" {
            givenPermissions(Permission.ROOT_ADMIN)

            getKeyOfOtherAccount() shouldBe HttpStatus.OK
        }

        "GET /v1/account-keys/{accountUid} should reject every other permission" {
            givenPermissions(
                Permission.ACCOUNT_ADMIN,
                Permission.MANAGE_EXTERNAL_IDP,
                Permission.MANAGE_SUB_ACCOUNTS,
                Permission.CASES_WRITE,
                Permission.MANAGE_REGIONS,
            )

            // GlobalExceptionHandler answers 401 to every AuthorizationException, a missing permission included
            getKeyOfOtherAccount() shouldBe HttpStatus.UNAUTHORIZED
        }

        "GET /v1/account-keys/{accountUid} should reject an anonymous request" {
            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(HttpRequest.GET<Any>("/v1/account-keys/$otherAccountUid"), String::class.java)
            }

            exception.status shouldBe HttpStatus.UNAUTHORIZED
        }
    }
}
