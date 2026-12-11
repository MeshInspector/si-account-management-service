package io.smileinspector.ams.controller

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.every
import io.smileinspector.ams.auth.context.UserSecurityContext
import io.smileinspector.ams.auth.permission.Permission
import io.smileinspector.ams.dto.AccountKeyResponseDto
import io.smileinspector.ams.entity.AccountKeyConfig
import io.smileinspector.ams.repository.AccountKeyConfigRepository
import java.util.UUID

@MicronautTest
class AccountKeyControllerTest(
    @Client("/") private val client: HttpClient,
    private val userSecurityContext: UserSecurityContext,
    private val accountKeyConfigRepository: AccountKeyConfigRepository,
) : StringSpec() {

    private val testAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val testUserUid = UUID.fromString("00000000-0000-0000-0000-000000000001")

    init {
        beforeTest {
            clearAllMocks(answers = false, recordedCalls = true)
            setupDefaultMocks()
        }

        "GET /v1/account-keys should return account key successfully" {
            val existingConfig = AccountKeyConfig.create(
                accountKey = "test-account-key-123",
                accountUid = testAccountUid,
            )
            coEvery { accountKeyConfigRepository.findByAccountUid(testAccountUid) } returns existingConfig

            val request = HttpRequest.GET<Any>("/v1/account-keys")
            val response = client.toBlocking().exchange(request, AccountKeyResponseDto::class.java)

            response.status shouldBe HttpStatus.OK
            response.body() shouldNotBe null
            response.body()!!.accountKey shouldBe "test-account-key-123"
        }

        "GET /v1/account-keys/{accountUid} should return the key of another account to a root admin" {
            val otherAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000003")
            coEvery { accountKeyConfigRepository.findByAccountUid(otherAccountUid) } returns AccountKeyConfig.create(
                accountKey = "other-account-key",
                accountUid = otherAccountUid,
            )

            val request = HttpRequest.GET<Any>("/v1/account-keys/$otherAccountUid")
            val response = client.toBlocking().exchange(request, AccountKeyResponseDto::class.java)

            response.status shouldBe HttpStatus.OK
            response.body()!!.accountKey shouldBe "other-account-key"
        }

        "GET /v1/account-keys should return 404 when account key not found" {
            coEvery { accountKeyConfigRepository.findByAccountUid(testAccountUid) } returns null

            val request = HttpRequest.GET<Any>("/v1/account-keys")
            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(request, AccountKeyResponseDto::class.java)
            }

            exception.status shouldBe HttpStatus.NOT_FOUND
        }
    }

    private fun setupDefaultMocks() {
        every { userSecurityContext.getCurrentUserUid() } returns testUserUid
        every { userSecurityContext.getAccountUid() } returns testAccountUid
        every { userSecurityContext.hasRootPermission() } returns true
        every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns false
        every { userSecurityContext.hasPermission(Permission.ROOT_ADMIN) } returns true

        coEvery { accountKeyConfigRepository.findByAccountUid(any()) } returns null
    }
}
