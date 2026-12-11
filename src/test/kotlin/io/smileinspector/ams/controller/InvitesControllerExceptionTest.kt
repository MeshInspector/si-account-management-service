package io.smileinspector.ams.controller

import io.kotest.assertions.throwables.shouldThrow
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.smileinspector.ams.dto.CreateInvitationRequestDto
import io.smileinspector.ams.dto.ErrorResponseDto
import io.smileinspector.ams.entity.Invitation
import io.smileinspector.ams.entity.InvitationStatus
import io.smileinspector.ams.repository.InvitationsRepository
import io.smileinspector.ams.auth.context.UserSecurityContext
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.mockk.every
import io.smileinspector.ams.auth.permission.Permission
import io.smileinspector.ams.config.DynamoDbTestContainer
import io.smileinspector.ams.repository.TestInvitationsRepository
import java.time.Instant
import java.util.UUID

@MicronautTest
class InvitesControllerExceptionTest(
    @Client("/") private val client: HttpClient,
    private val invitationsRepository: InvitationsRepository,
    private val testInvitationsRepository: TestInvitationsRepository,
    private val userSecurityContext: UserSecurityContext,
) : StringSpec() {

    companion object {
        private val dynamoDBContainer = DynamoDbTestContainer()

        init {
            dynamoDBContainer.start()
        }
    }

    init {
        beforeTest {
            testInvitationsRepository.createTables()
        }

        "POST /v1/invitations should return 400 for invalid email format" {
            // Given
            val createRequest = CreateInvitationRequestDto(
                email = "invalid-email-format",
                accountUid = "test-account-uid"
            )

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.POST("/v1/invitations", createRequest)
                val response = client.toBlocking().exchange(request, String::class.java)

                // Then
                response.status shouldBe HttpStatus.BAD_REQUEST
            }
        }

        "POST /v1/invitations should return 400 for empty email" {
            // Given
            val createRequest = CreateInvitationRequestDto(
                email = "",
                accountUid = "test-account-uid"
            )

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.POST("/v1/invitations", createRequest)
                val response = client.toBlocking().exchange(request, String::class.java)

                // Then
                response.status shouldBe HttpStatus.BAD_REQUEST
            }
        }

        "POST /v1/invitations should return 400 for null email" {
            // Given
            val createRequest = mapOf(
                "accountUid" to "test-account-uid"
            )

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.POST("/v1/invitations", createRequest)
                val response = client.toBlocking().exchange(request, String::class.java)

                // Then
                response.status shouldBe HttpStatus.BAD_REQUEST
            }
        }

        "POST /v1/invitations should return 400 for invalid JSON" {
            // Given
            val invalidJson = """{"email": "test@example.com", "accountUid": "test-account-uid" invalid}"""

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.POST("/v1/invitations", invalidJson)
                val response = client.toBlocking().exchange(request, String::class.java)

                // Then
                response.status shouldBe HttpStatus.BAD_REQUEST
            }
        }

        "GET /v1/invitations/{uid} should return 404 for non-existent invite" {
            // Given
            val testUserUid = UUID.randomUUID()
            val testAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            val nonExistentUid = "non-existent-uid"

            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns testAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns false

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.GET<Any>("/v1/invitations/$nonExistentUid")
                val response = client.toBlocking().exchange(request, ErrorResponseDto::class.java)

                // Then
                response.status shouldBe HttpStatus.NOT_FOUND
                response.body() shouldNotBe null
                response.body()!!.status shouldBe HttpStatus.NOT_FOUND.code
                response.body()!!.error shouldBe HttpStatus.NOT_FOUND.reason
                response.body()!!.message shouldNotBe null
                response.body()!!.path shouldBe "/v1/invitations/$nonExistentUid"
            }
        }

        "POST /v1/invitations/{uid}/cancel should return 404 for non-existent invite" {
            // Given
            val testUserUid = UUID.randomUUID()
            val testAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            val nonExistentUid = "non-existent-uid"

            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns testAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns false

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.POST("/v1/invitations/$nonExistentUid/cancel", null)
                val response = client.toBlocking().exchange(request, ErrorResponseDto::class.java)

                // Then
                response.status shouldBe HttpStatus.NOT_FOUND
                response.body() shouldNotBe null
                response.body()!!.status shouldBe HttpStatus.NOT_FOUND.code
            }
        }

        "POST /v1/invitations/non-existent-uid/accept should return 404 for non-existent invite" {
            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.POST("/v1/invitations/non-existent-uid/accept", null)
                val response = client.toBlocking().exchange(request, ErrorResponseDto::class.java)

                // Then
                response.status shouldBe HttpStatus.NOT_FOUND
                response.body() shouldNotBe null
                response.body()!!.status shouldBe HttpStatus.NOT_FOUND.code
                response.body()!!.path shouldBe "/v1/invitations/non-existent-uid/accept"
            }
        }

        "POST /v1/invitations/{uid}/accept should return 400 for expired invite" {
            // Given
            val invitation = Invitation.create(
                accountUid = "test-account-uid",
                email = "expired@example.com",
                invitedByUid = "test-user-uid",
                expiresInDays = -1 // Expired
            )
            invitationsRepository.save(invitation)

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.POST("/v1/invitations/${invitation.uid}/accept", null)
                val response = client.toBlocking().exchange(request, ErrorResponseDto::class.java)

                // Then
                response.status shouldBe HttpStatus.BAD_REQUEST
                response.body() shouldNotBe null
                response.body()!!.status shouldBe HttpStatus.BAD_REQUEST.code
                response.body()!!.error shouldBe HttpStatus.BAD_REQUEST.reason
            }
        }

        "POST /v1/invitations/{uid}/accept should return 400 for already accepted invite" {
            // Given
            val invitation = Invitation.create(
                accountUid = "test-account-uid",
                email = "already-accepted@example.com",
                invitedByUid = "test-user-uid"
            ).apply {
                status = InvitationStatus.ACCEPTED
                acceptedAt = Instant.now().toString()
            }
            invitationsRepository.save(invitation)

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.POST("/v1/invitations/${invitation.uid}/accept", null)
                val response = client.toBlocking().exchange(request, ErrorResponseDto::class.java)

                // Then
                response.status shouldBe HttpStatus.BAD_REQUEST
                response.body() shouldNotBe null
                response.body()!!.status shouldBe HttpStatus.BAD_REQUEST.code
            }
        }

        "POST /v1/invitations/{uid}/accept should return 400 for cancelled invite" {
            // Given
            val invitation = Invitation.create(
                accountUid = "test-account-uid",
                email = "cancelled@example.com",
                invitedByUid = "test-user-uid"
            ).apply {
                status = InvitationStatus.CANCELLED
            }
            invitationsRepository.save(invitation)

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.POST("/v1/invitations/${invitation.uid}/accept", null)
                val response = client.toBlocking().exchange(request, ErrorResponseDto::class.java)

                // Then
                response.status shouldBe HttpStatus.BAD_REQUEST
                response.body() shouldNotBe null
                response.body()!!.status shouldBe HttpStatus.BAD_REQUEST.code
            }
        }

        "POST /v1/invitations should return 403 for insufficient permissions" {
            // Given
            val createRequest = CreateInvitationRequestDto(
                email = "test@example.com",
                accountUid = "test-account-uid"
            )
            val testUserUid = UUID.randomUUID()
            val testAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")

            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns testAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns false
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns false

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.POST("/v1/invitations", createRequest)
                val response = client.toBlocking().exchange(request, String::class.java)

                // Then
                response.status shouldBe HttpStatus.FORBIDDEN
            }
        }

        "GET /v1/invitations should return 403 for insufficient permissions" {
            // Given
            val testUserUid = UUID.randomUUID()
            val testAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")

            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns testAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns false
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns false

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.GET<Any>("/v1/invitations")
                val response = client.toBlocking().exchange(request, String::class.java)

                // Then
                response.status shouldBe HttpStatus.FORBIDDEN
            }
        }

        "GET /v1/invitations/{uid} should return 403 for insufficient permissions" {
            // Given
            val testUserUid = UUID.randomUUID()
            val testAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            val invitation = Invitation.create(
                accountUid = "test-account-uid",
                email = "test@example.com",
                invitedByUid = testUserUid.toString()
            )
            invitationsRepository.save(invitation)

            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns testAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns false
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns false

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.GET<Any>("/v1/invitations/${invitation.uid}")
                val response = client.toBlocking().exchange(request, String::class.java)

                // Then
                response.status shouldBe HttpStatus.FORBIDDEN
            }
        }

        "POST /v1/invitations/{uid}/cancel should return 403 for insufficient permissions" {
            // Given
            val testUserUid = UUID.randomUUID()
            val testAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            val invitation = Invitation.create(
                accountUid = "test-account-uid",
                email = "test@example.com",
                invitedByUid = testUserUid.toString()
            )
            invitationsRepository.save(invitation)

            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns testAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns false
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns false

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.POST("/v1/invitations/${invitation.uid}/cancel", null)
                val response = client.toBlocking().exchange(request, String::class.java)

                // Then
                response.status shouldBe HttpStatus.FORBIDDEN
            }
        }

        "DELETE /v1/invitations/{uid} should return 404 for non-existent invite" {
            // Given
            val testUserUid = UUID.randomUUID()
            val testAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            val nonExistentUid = "non-existent-uid"

            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns testAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns false

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.DELETE<Any>("/v1/invitations/$nonExistentUid")
                val response = client.toBlocking().exchange(request, ErrorResponseDto::class.java)

                // Then
                response.status shouldBe HttpStatus.NOT_FOUND
                response.body() shouldNotBe null
                response.body()!!.status shouldBe HttpStatus.NOT_FOUND.code
            }
        }

        "DELETE /v1/invitations/{uid} should return 403 for insufficient permissions" {
            // Given
            val testUserUid = UUID.randomUUID()
            val testAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            val invitation = Invitation.create(
                accountUid = "test-account-uid",
                email = "test@example.com",
                invitedByUid = testUserUid.toString()
            )
            invitationsRepository.save(invitation)

            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns testAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns false
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns false

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.DELETE<Any>("/v1/invitations/${invitation.uid}")
                val response = client.toBlocking().exchange(request, String::class.java)

                // Then
                response.status shouldBe HttpStatus.FORBIDDEN
            }
        }

        "GET /v1/invitations should return 400 for invalid limit parameter" {
            // Given
            val testUserUid = UUID.randomUUID()
            val testAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")

            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns testAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns false

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.GET<Any>("/v1/invitations?limit=invalid")
                val response = client.toBlocking().exchange(request, String::class.java)

                // Then
                response.status shouldBe HttpStatus.BAD_REQUEST
            }
        }

        "GET /v1/invitations should return 400 for negative limit parameter" {
            // Given
            val testUserUid = UUID.randomUUID()
            val testAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")

            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns testAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns false

            // When
            shouldThrow<HttpClientResponseException> {
                val request = HttpRequest.GET<Any>("/v1/invitations?limit=-1")
                val response = client.toBlocking().exchange(request, String::class.java)

                // Then
                response.status shouldBe HttpStatus.BAD_REQUEST
            }
        }
    }
}
