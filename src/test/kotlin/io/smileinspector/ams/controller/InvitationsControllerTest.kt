package io.smileinspector.ams.controller

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.inspectors.forAll
import io.kotest.inspectors.forAny
import io.kotest.inspectors.forAtLeastOne
import io.kotest.inspectors.forSome
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.micronaut.context.annotation.Property
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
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
import io.smileinspector.ams.client.UsersApiClient
import io.smileinspector.ams.client.dto.MoveUserToAccountRequestDto
import io.smileinspector.ams.client.dto.AccountDto
import io.smileinspector.ams.client.dto.UserExistsRequestDto
import io.smileinspector.ams.client.dto.UserExistsResponseDto
import io.smileinspector.ams.client.dto.UsersLimitDto
import io.smileinspector.ams.config.DynamoDbTestContainer
import io.smileinspector.ams.dto.CreateInvitationRequestDto
import io.smileinspector.ams.dto.InvitationListResponseDto
import io.smileinspector.ams.dto.InvitationResponseDto
import io.smileinspector.ams.dto.SendEmailDto
import io.smileinspector.ams.entity.Invitation
import io.smileinspector.ams.entity.InvitationStatus
import io.smileinspector.ams.repository.InvitationsRepository
import io.smileinspector.ams.repository.TestInvitationsRepository
import io.smileinspector.ams.service.EmailService
import io.smileinspector.ams.service.TemplateName
import java.net.URLEncoder
import java.time.Instant
import java.nio.charset.StandardCharsets
import java.util.UUID

@MicronautTest
class InvitationsControllerTest(
    @Client("/") private val client: HttpClient,
    private val invitationsRepository: InvitationsRepository,
    private val testInvitationsRepository: TestInvitationsRepository,
    private val userSecurityContext: UserSecurityContext,
    private val cloudApiClient: CloudApiClient,
    private val usersApiClient: UsersApiClient,
    private val emailService: EmailService,
    @Property(name = "invitations.base-url") private val baseUrl: String,
    @Property(name = "invitations.portal-url") private val portalUrl: String,
) : StringSpec() {

    companion object {
        private val dynamoDBContainer = DynamoDbTestContainer()

        init {
            dynamoDBContainer.start()
        }
    }

    init {
        beforeTest {
            clearAllMocks(
                answers = false,
                recordedCalls = true
            )
            testInvitationsRepository.createTables()
            val testUserUid = UUID.fromString("00000000-0000-0000-0000-000000000001")
            val currentAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns currentAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.getAccountName() } returns "Current Account Name"
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true
            every { userSecurityContext.hasPermission(Permission.ROOT_ADMIN) } returns false
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns false
            coEvery { cloudApiClient.fetchUsersLimit(any()) } returns UsersLimitDto(current = 0, max = null)
        }

        "should list invitations of a sub-account for its parent account" {
            val subAccountUid = UUID.randomUUID()
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns true
            coEvery { cloudApiClient.fetchAccount(subAccountUid) } returns AccountDto(
                uid = subAccountUid,
                accountName = "Sub Account",
                appName = "SMILEINSPECTOR",
                parentAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002"),
            )
            val invitation = Invitation.create(
                accountUid = subAccountUid.toString(),
                email = "sub-invitee@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000001"
            )
            invitationsRepository.save(invitation)

            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/invitations?accountUid=$subAccountUid"),
                InvitationListResponseDto::class.java,
            )

            response.status shouldBe HttpStatus.OK
            response.body()!!.items.map { it.uid } shouldBe listOf(invitation.uid)
        }

        "should forbid listing invitations of a sub-account of another parent" {
            val foreignSubAccountUid = UUID.randomUUID()
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns true
            coEvery { cloudApiClient.fetchAccount(foreignSubAccountUid) } returns AccountDto(
                uid = foreignSubAccountUid,
                accountName = "Foreign Sub Account",
                appName = "SMILEINSPECTOR",
                parentAccountUid = UUID.randomUUID(),
            )

            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(
                    HttpRequest.GET<Any>("/v1/invitations?accountUid=$foreignSubAccountUid"),
                    InvitationListResponseDto::class.java,
                )
            }

            exception.status shouldBe HttpStatus.FORBIDDEN
        }

        "should invite into a sub-account with the sub-account name for its parent account" {
            val subAccountUid = UUID.randomUUID()
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns true
            coEvery { cloudApiClient.fetchAccount(subAccountUid) } returns AccountDto(
                uid = subAccountUid,
                accountName = "Sub Account",
                appName = "SMILEINSPECTOR",
                parentAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002"),
            )

            val response = client.toBlocking().exchange(
                HttpRequest.POST(
                    "/v1/invitations",
                    CreateInvitationRequestDto(email = "sub-new@example.com", accountUid = subAccountUid.toString()),
                ),
                InvitationResponseDto::class.java,
            )

            response.status shouldBe HttpStatus.CREATED
            response.body()!!.accountUid shouldBe subAccountUid.toString()
            response.body()!!.accountName shouldBe "Sub Account"
            coVerify(exactly = 1) { cloudApiClient.fetchAccount(subAccountUid) }
        }

        "should cancel and delete an invitation of a sub-account for its parent account" {
            val subAccountUid = UUID.randomUUID()
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns true
            coEvery { cloudApiClient.fetchAccount(subAccountUid) } returns AccountDto(
                uid = subAccountUid,
                accountName = "Sub Account",
                appName = "SMILEINSPECTOR",
                parentAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002"),
            )
            val invitation = Invitation.create(
                accountUid = subAccountUid.toString(),
                email = "sub-cancel@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000001"
            )
            invitationsRepository.save(invitation)

            client.toBlocking().exchange<Any, Any>(HttpRequest.POST("/v1/invitations/${invitation.uid}/cancel", null))
                .status shouldBe HttpStatus.NO_CONTENT
            invitationsRepository.findOneByUid(invitation.uid)!!.status shouldBe InvitationStatus.CANCELLED

            client.toBlocking().exchange<Any, Any>(HttpRequest.DELETE("/v1/invitations/${invitation.uid}"))
                .status shouldBe HttpStatus.NO_CONTENT
            invitationsRepository.findOneByUid(invitation.uid) shouldBe null
        }

        "should forbid cancelling an invitation of a sub-account of another parent" {
            val foreignSubAccountUid = UUID.randomUUID()
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns true
            coEvery { cloudApiClient.fetchAccount(foreignSubAccountUid) } returns AccountDto(
                uid = foreignSubAccountUid,
                accountName = "Foreign Sub Account",
                appName = "SMILEINSPECTOR",
                parentAccountUid = UUID.randomUUID(),
            )
            val invitation = Invitation.create(
                accountUid = foreignSubAccountUid.toString(),
                email = "foreign-cancel@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000009"
            )
            invitationsRepository.save(invitation)

            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange<Any, Any>(HttpRequest.POST("/v1/invitations/${invitation.uid}/cancel", null))
            }

            exception.status shouldBe HttpStatus.FORBIDDEN
            invitationsRepository.findOneByUid(invitation.uid)!!.status shouldBe InvitationStatus.PENDING
        }

        "should forbid listing invitations of another account without manage_sub_accounts" {
            val otherAccountUid = UUID.randomUUID()

            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(
                    HttpRequest.GET<Any>("/v1/invitations?accountUid=$otherAccountUid"),
                    InvitationListResponseDto::class.java,
                )
            }

            exception.status shouldBe HttpStatus.FORBIDDEN
            coVerify(exactly = 0) { cloudApiClient.fetchAccount(otherAccountUid) }
        }

        "should create invite successfully" {
            val createRequest = CreateInvitationRequestDto(email = "test@example.com")

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null
            response.body()!!.email shouldBe "test@example.com"
            response.body()!!.roleUids shouldBe emptyList()
            response.body()!!.emailSent shouldBe true

            // Verify existsByEmail was called
            coVerify(exactly = 1) {
                cloudApiClient.existsByEmail(UserExistsRequestDto("test@example.com"))
            }

            // Verify email was sent for new invitation
            coVerify(exactly = 1) {
                emailService.sendEmail(
                    match<SendEmailDto> {
                        it.to == "test@example.com" &&
                        it.templateName == TemplateName.INVITATION &&
                        it.templateParams.containsKey("organizationName") &&
                        it.templateParams.containsKey("invitationLink")
                    }
                )
            }
        }

        "should refuse an invitation when the account has reached its users limit" {
            coEvery { cloudApiClient.fetchUsersLimit(any()) } returns UsersLimitDto(current = 50, max = 50)

            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(
                    HttpRequest.POST("/v1/invitations", CreateInvitationRequestDto(email = "full@example.com")),
                    InvitationResponseDto::class.java,
                )
            }

            exception.status shouldBe HttpStatus.BAD_REQUEST
            exception.response.getBody(String::class.java).get().contains("limit of 50 users") shouldBe true
            invitationsRepository.findOneByEmailAndStatus("full@example.com", "00000000-0000-0000-0000-000000000002") shouldBe null
            coVerify(exactly = 0) { emailService.sendEmail(any()) }
        }

        "should create an invitation when users limit is unavailable" {
            coEvery { cloudApiClient.fetchUsersLimit(any()) } throws RuntimeException("UMS is down")

            val response = client.toBlocking().exchange(
                HttpRequest.POST("/v1/invitations", CreateInvitationRequestDto(email = "ums-down@example.com")),
                InvitationResponseDto::class.java,
            )

            response.status shouldBe HttpStatus.CREATED
        }

        "should include redirectTo in invitation link when provided" {
            val redirectTo = "https://example.com/welcome?from=invite&lang=en"
            val encodedRedirectTo = URLEncoder.encode(redirectTo, StandardCharsets.UTF_8)
            val createRequest = CreateInvitationRequestDto(
                email = "redirect@example.com",
                redirectTo = redirectTo
            )

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null

            coVerify(exactly = 1) {
                emailService.sendEmail(
                    match<SendEmailDto> {
                        val invitationLink = it.templateParams["invitationLink"]?.toString() ?: ""
                        invitationLink.contains("callback_url=$encodedRedirectTo")
                    }
                )
            }
        }

        "should send a single invitation link built from the base url" {
            val email = "single-link@example.com"
            val encodedEmail = URLEncoder.encode(email, StandardCharsets.UTF_8)
            val createRequest = CreateInvitationRequestDto(email = email)

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED

            coVerify(exactly = 1) {
                emailService.sendEmail(
                    match<SendEmailDto> {
                        val link = it.templateParams["invitationLink"] ?: ""
                        it.to == email &&
                        link.startsWith("$baseUrl?accountUid=") &&
                        link.contains("email=$encodedEmail") &&
                        !it.templateParams.containsKey("loginInvitationLink")
                    }
                )
            }
        }

        "should save redirectTo in invitation entity" {
            val redirectTo = "https://example.com/post-invite"
            val createRequest = CreateInvitationRequestDto(
                email = "redirect-save@example.com",
                redirectTo = redirectTo
            )

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null

            val savedInvitation = invitationsRepository.findOneByEmailAndStatus(
                "redirect-save@example.com",
                "00000000-0000-0000-0000-000000000002",
                InvitationStatus.PENDING
            )
            savedInvitation shouldNotBe null
            savedInvitation!!.redirectTo shouldBe redirectTo
        }

        "should create invite successfully when user does not exist" {
            val testEmail = "new-user@example.com"
            val createRequest = CreateInvitationRequestDto(email = testEmail)

            // Mock existsByEmail to return false (user does not exist)
            coEvery { cloudApiClient.existsByEmail(UserExistsRequestDto(testEmail)) } returns UserExistsResponseDto(exists = false)

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null
            response.body()!!.email shouldBe testEmail

            // Verify existsByEmail was called with correct email
            coVerify(exactly = 1) {
                cloudApiClient.existsByEmail(UserExistsRequestDto(testEmail))
            }

            // Verify email was sent
            coVerify(exactly = 1) {
                emailService.sendEmail(
                    match<SendEmailDto> {
                        it.to == testEmail &&
                        it.templateName == TemplateName.INVITATION
                    }
                )
            }
        }

        "should list invites successfully" {
            val invitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = "already-accepted@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            invitationsRepository.save(invitation)

            val request = HttpRequest.GET<Any>("/v1/invitations")
            val response = client.toBlocking().exchange(request, InvitationListResponseDto::class.java)

            response.status shouldBe HttpStatus.OK
            response.body() shouldNotBe null
            response.body()!!.items.size shouldBeGreaterThan 0
            response.body()!!.items.forAtLeastOne { invitationResponse -> 
                invitationResponse.uid shouldBe invitation.uid
                invitationResponse.roleUids shouldBe emptyList()
            }
        }

        "should cancel invite successfully" {
            val invitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = "already-accepted@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            invitationsRepository.save(invitation)

            val request = HttpRequest.POST("/v1/invitations/${invitation.uid}/cancel", null)
            val response = client.toBlocking().exchange(request, String::class.java)

            response.status shouldBe HttpStatus.NO_CONTENT
        }

        "should delete invite successfully" {
            val invitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = "to-delete@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            invitationsRepository.save(invitation)

            val request = HttpRequest.DELETE<Any>("/v1/invitations/${invitation.uid}")
            val response = client.toBlocking().exchange(request, String::class.java)

            response.status shouldBe HttpStatus.NO_CONTENT

            // Verify invitation is deleted
            val deletedInvitation = invitationsRepository.findOneByUid(invitation.uid)
            deletedInvitation shouldBe null
        }

        "should accept invite successfully with API_TOKEN" {
            val invitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = "already-accepted@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            invitationsRepository.save(invitation)

            val request = HttpRequest.POST("/v1/invitations/${invitation.uid}/accept", null)
                .header("Authorization", "Bearer test-api-token-12345")
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.OK
            response.body() shouldNotBe null
            response.body()!!.status shouldBe "ACCEPTED"
        }

        "should search invitations by email" {
            // Given
            val testEmail = "search-test@example.com"
            val accountUid = "00000000-0000-0000-0000-000000000002"
            val invitation1 = Invitation.create(
                accountUid = accountUid,
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            val invitation2 = Invitation.create(
                accountUid = accountUid,
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            ).apply {
                status = InvitationStatus.ACCEPTED
            }
            invitationsRepository.save(invitation1)
            invitationsRepository.save(invitation2)

            // When
            val request = HttpRequest.GET<Any>("/v1/invitations?email=$testEmail")
            val response = client.toBlocking().exchange(request, InvitationListResponseDto::class.java)

            // Then
            response.status shouldBe HttpStatus.OK
            response.body() shouldNotBe null
            val items = response.body()!!.items
            items.size shouldBeGreaterThan 0
            items.forAll { it.email shouldBe testEmail }
            items.forSome { it.uid shouldBe invitation1.uid }
            items.forSome { it.uid shouldBe invitation2.uid }
        }

        "should search invitations by email and status" {
            // Given
            val testEmail = "search-status-test@example.com"
            val accountUid = "00000000-0000-0000-0000-000000000002"
            val pendingInvitation = Invitation.create(
                accountUid = accountUid,
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            val acceptedInvitation = Invitation.create(
                accountUid = accountUid,
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            ).apply {
                status = InvitationStatus.ACCEPTED
            }
            invitationsRepository.save(pendingInvitation)
            invitationsRepository.save(acceptedInvitation)

            // When - search for PENDING invitations
            val request = HttpRequest.GET<Any>("/v1/invitations?email=$testEmail&status=PENDING")
            val response = client.toBlocking().exchange(request, InvitationListResponseDto::class.java)

            // Then
            response.status shouldBe HttpStatus.OK
            response.body() shouldNotBe null
            val items = response.body()!!.items
            items.size shouldBeGreaterThan 0
            items.forAll { it.email shouldBe testEmail }
            items.forAll { it.status shouldBe "PENDING" }
            items.forAll { it.uid shouldBe pendingInvitation.uid }
            items.map { it.uid } shouldNotContain acceptedInvitation.uid
        }

        "should search invitations by status only" {
            // Given
            val accountUid = "00000000-0000-0000-0000-000000000002"
            val pendingInvitation = Invitation.create(
                accountUid = accountUid,
                email = "pending@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            val acceptedInvitation = Invitation.create(
                accountUid = accountUid,
                email = "accepted@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            ).apply {
                status = InvitationStatus.ACCEPTED
            }
            invitationsRepository.save(pendingInvitation)
            invitationsRepository.save(acceptedInvitation)

            // When - search for ACCEPTED invitations
            val request = HttpRequest.GET<Any>("/v1/invitations?status=ACCEPTED")
            val response = client.toBlocking().exchange(request, InvitationListResponseDto::class.java)

            // Then
            response.status shouldBe HttpStatus.OK
            response.body() shouldNotBe null
            val items = response.body()!!.items
            items.size shouldBeGreaterThan 0
            items.forAll { it.status shouldBe "ACCEPTED" }
            items.forSome { it.uid shouldBe acceptedInvitation.uid }
            items.map { it.uid } shouldNotContain pendingInvitation.uid
        }

        "should filter invitations by accountUid when searching by email" {
            // Given
            val testEmail = "filter-test@example.com"
            val accountUid1 = "00000000-0000-0000-0000-000000000002"
            val accountUid2 = "00000000-0000-0000-0000-000000000004"
            val invitation1 = Invitation.create(
                accountUid = accountUid1,
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            val invitation2 = Invitation.create(
                accountUid = accountUid2,
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            invitationsRepository.save(invitation1)
            invitationsRepository.save(invitation2)

            // When - search by email (should only return invitations for current account)
            val request = HttpRequest.GET<Any>("/v1/invitations?email=$testEmail")
            val response = client.toBlocking().exchange(request, InvitationListResponseDto::class.java)

            // Then
            response.status shouldBe HttpStatus.OK
            response.body() shouldNotBe null
            val items = response.body()!!.items
            items.forAny { it.email shouldBe testEmail }
            items.forAny { it.accountUid shouldBe accountUid1 }
            items.forAny { it.uid shouldBe invitation1.uid }
        }

        "POST /v1/invitations should call fetchAccount when user is root admin and accountUids differ" {
            // Given
            val testUserUid = UUID.fromString("00000000-0000-0000-0000-000000000001")
            val currentAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            val targetAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000003")
            val testEmail = "test-fetch@example.com"
            val accountName = "Target Account Name"

            val createRequest = CreateInvitationRequestDto(
                email = testEmail,
                accountUid = targetAccountUid.toString()
            )

            val accountDto = AccountDto(
                uid = targetAccountUid,
                accountName = accountName,
                appName = "TestApp",
                disabled = false
            )

            // Mock UserSecurityContext - root admin with different account
            // Root admin can manage invitations in any account, so canManageInvitations will return true
            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns currentAccountUid
            every { userSecurityContext.hasRootPermission() } returns true
            every { userSecurityContext.getAccountName() } returns "Current Account Name"
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns false
            every { userSecurityContext.hasPermission(Permission.ROOT_ADMIN) } returns true

            // Mock CloudApiClient
            coEvery { cloudApiClient.fetchAccount(targetAccountUid) } returns accountDto

            // When
            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            // Then
            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null

            // Verify fetchAccount was called
            coVerify(exactly = 1) { cloudApiClient.fetchAccount(targetAccountUid) }

            // Verify email was sent for new invitation
            coVerify(exactly = 1) {
                emailService.sendEmail(
                    match<SendEmailDto> {
                        it.to == testEmail &&
                        it.subject.contains(accountName) &&
                        it.templateName == TemplateName.INVITATION &&
                        it.templateParams.containsKey("organizationName") &&
                        it.templateParams.containsKey("invitationLink")
                    }
                )
            }
        }

        "POST /v1/invitations should NOT call fetchAccount when user is not root admin" {
            // Given
            val testUserUid = UUID.fromString("00000000-0000-0000-0000-000000000001")
            val currentAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            val testEmail = "test-no-fetch@example.com"

            val createRequest = CreateInvitationRequestDto(
                email = testEmail,
                accountUid = currentAccountUid.toString() // Use same account to pass access control
            )

            // Mock UserSecurityContext - user is NOT root admin, but has ACCOUNT_ADMIN for current account
            // This allows canManageInvitations to return true (accountUid == currentAccountUid && hasAccountAdminPermission)
            // But fetchAccount won't be called because user is not root admin
            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns currentAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.getAccountName() } returns "Current Account Name"
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true
            every { userSecurityContext.hasPermission(Permission.ROOT_ADMIN) } returns false

            // When
            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            // Then
            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null

            // Verify fetchAccount was NOT called
            coVerify(exactly = 0) { cloudApiClient.fetchAccount(any()) }

            // Verify email was sent for new invitation
            coVerify(exactly = 1) {
                emailService.sendEmail(
                    match<SendEmailDto> {
                        it.to == testEmail &&
                        it.templateName == TemplateName.INVITATION &&
                        it.templateParams.containsKey("organizationName") &&
                        it.templateParams.containsKey("invitationLink")
                    }
                )
            }
        }

        "POST /v1/invitations should NOT call fetchAccount when accountUids are the same" {
            // Given
            val testUserUid = UUID.fromString("00000000-0000-0000-0000-000000000001")
            val currentAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            val testEmail = "test-same-account@example.com"

            val createRequest = CreateInvitationRequestDto(
                email = testEmail,
                accountUid = currentAccountUid.toString() // Same as current account
            )

            // Mock UserSecurityContext - user IS root admin but accountUids are the same
            // Root admin can manage invitations, but fetchAccount won't be called because accountUids are the same
            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns currentAccountUid
            every { userSecurityContext.hasRootPermission() } returns true
            every { userSecurityContext.getAccountName() } returns "Current Account Name"
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns false
            every { userSecurityContext.hasPermission(Permission.ROOT_ADMIN) } returns true

            // When
            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            // Then
            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null

            // Verify fetchAccount was NOT called
            coVerify(exactly = 0) { cloudApiClient.fetchAccount(any<UUID>()) }

            // Verify email was sent for new invitation
            coVerify(exactly = 1) {
                emailService.sendEmail(
                    match<SendEmailDto> {
                        it.to == testEmail &&
                        it.templateName == TemplateName.INVITATION &&
                        it.templateParams.containsKey("organizationName") &&
                        it.templateParams.containsKey("invitationLink")
                    }
                )
            }
        }

        "should NOT send email when invitation already exists and shouldResend is false" {
            // Given
            val testUserUid = UUID.fromString("00000000-0000-0000-0000-000000000001")
            val currentAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            val testEmail = "existing-invite@example.com"
            val existingInvitation = Invitation.create(
                accountUid = currentAccountUid.toString(),
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            invitationsRepository.save(existingInvitation)

            val createRequest = CreateInvitationRequestDto(
                email = testEmail,
                shouldResend = false
            )

            // Mock UserSecurityContext
            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns currentAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.getAccountName() } returns "Test Account"
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true
            every { userSecurityContext.hasPermission(Permission.ROOT_ADMIN) } returns false

            // When
            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            // Then
            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null

            response.body()!!.emailSent shouldBe false

            // Verify email was NOT sent (shouldResend = false)
            coVerify(exactly = 0) { emailService.sendEmail(any<SendEmailDto>()) }
        }

        "should send email when invitation already exists and shouldResend is true" {
            // Given
            val testUserUid = UUID.fromString("00000000-0000-0000-0000-000000000001")
            val currentAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            val testEmail = "resend-invite@example.com"
            val existingInvitation = Invitation.create(
                accountUid = currentAccountUid.toString(),
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            invitationsRepository.save(existingInvitation)

            val createRequest = CreateInvitationRequestDto(
                email = testEmail,
                shouldResend = true
            )

            // Mock UserSecurityContext
            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns currentAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.getAccountName() } returns "Test Account"
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true
            every { userSecurityContext.hasPermission(Permission.ROOT_ADMIN) } returns false

            // When
            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            // Then
            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null

            // Verify email was sent (shouldResend = true)
            coVerify(exactly = 1) {
                emailService.sendEmail(
                    match<SendEmailDto> {
                        it.to == testEmail &&
                        it.templateName == TemplateName.INVITATION &&
                        it.templateParams.containsKey("organizationName") &&
                        it.templateParams.containsKey("invitationLink")
                    }
                )
            }
        }

        "should update roleUids when resending existing invitation with shouldResend is true" {
            // Given
            val testUserUid = UUID.fromString("00000000-0000-0000-0000-000000000001")
            val currentAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            val testEmail = "resend-roles@example.com"
            val oldRoleUids = listOf("old-role-1", "old-role-2")
            val newRoleUids = listOf("new-role-1", "new-role-2", "new-role-3")
            
            val existingInvitation = Invitation.create(
                accountUid = currentAccountUid.toString(),
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003",
                roleUids = oldRoleUids
            )
            invitationsRepository.save(existingInvitation)

            val createRequest = CreateInvitationRequestDto(
                email = testEmail,
                shouldResend = true,
                roleUids = newRoleUids
            )

            // Mock UserSecurityContext
            every { userSecurityContext.getCurrentUserUid() } returns testUserUid
            every { userSecurityContext.getAccountUid() } returns currentAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.getAccountName() } returns "Test Account"
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true
            every { userSecurityContext.hasPermission(Permission.ROOT_ADMIN) } returns false

            // When
            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            // Then
            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null
            response.body()!!.roleUids shouldBe newRoleUids

            // Verify invitation was updated with new roleUids
            val updatedInvitation = invitationsRepository.findOneByUid(existingInvitation.uid)
            updatedInvitation shouldNotBe null
            updatedInvitation!!.roleUids shouldBe newRoleUids

            // Verify email was sent
            coVerify(exactly = 1) {
                emailService.sendEmail(
                    match<SendEmailDto> {
                        it.to == testEmail &&
                        it.templateName == TemplateName.INVITATION
                    }
                )
            }
        }

        "should keep roleUids when resending existing invitation without roleUids" {
            val testEmail = "resend-keep-roles@example.com"
            val existingRoleUids = listOf("kept-role-1", "kept-role-2")
            val existingInvitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003",
                roleUids = existingRoleUids
            )
            invitationsRepository.save(existingInvitation)

            val createRequest = CreateInvitationRequestDto(email = testEmail, shouldResend = true)

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body()!!.roleUids shouldBe existingRoleUids
            response.body()!!.emailSent shouldBe true

            invitationsRepository.findOneByUid(existingInvitation.uid)!!.roleUids shouldBe existingRoleUids
        }

        "should clear roleUids when resending existing invitation with empty roleUids" {
            val testEmail = "resend-clear-roles@example.com"
            val existingInvitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003",
                roleUids = listOf("dropped-role")
            )
            invitationsRepository.save(existingInvitation)

            val createRequest = CreateInvitationRequestDto(email = testEmail, shouldResend = true, roleUids = emptyList())

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body()!!.roleUids shouldBe emptyList()

            invitationsRepository.findOneByUid(existingInvitation.uid)!!.roleUids shouldBe emptyList()
        }

        "should send email for cancelled invitation even when shouldResend is false" {
            val testEmail = "cancelled-invite@example.com"
            val cancelledInvitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            ).apply {
                status = InvitationStatus.CANCELLED
            }
            invitationsRepository.save(cancelledInvitation)

            val createRequest = CreateInvitationRequestDto(email = testEmail, shouldResend = false)

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body()!!.uid shouldBe cancelledInvitation.uid
            response.body()!!.status shouldBe InvitationStatus.PENDING.value
            response.body()!!.emailSent shouldBe true

            coVerify(exactly = 1) {
                emailService.sendEmail(match<SendEmailDto> { it.to == testEmail })
            }
        }

        "should send email for pending invitation that is past expiresAt even when shouldResend is false" {
            val testEmail = "stale-pending-invite@example.com"
            val stalePendingInvitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            ).apply {
                expiresAt = Instant.now().minusSeconds(60).toString()
            }
            invitationsRepository.save(stalePendingInvitation)

            val createRequest = CreateInvitationRequestDto(email = testEmail, shouldResend = false)

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body()!!.uid shouldBe stalePendingInvitation.uid
            Instant.parse(response.body()!!.expiresAt).isAfter(Instant.now()) shouldBe true

            coVerify(exactly = 1) {
                emailService.sendEmail(match<SendEmailDto> { it.to == testEmail })
            }
        }

        "should send email when invitation is ACCEPTED but the user was never created" {
            val testEmail = "accepted-without-user@example.com"
            val acceptedInvitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            ).apply {
                status = InvitationStatus.ACCEPTED
                acceptedAt = Instant.now().minusSeconds(3600).toString()
            }
            invitationsRepository.save(acceptedInvitation)

            // The user does not exist in UMS, so the ACCEPTED invitation is stuck and has to be sent again
            coEvery { cloudApiClient.existsByEmail(UserExistsRequestDto(testEmail)) } returns UserExistsResponseDto(exists = false)

            val createRequest = CreateInvitationRequestDto(email = testEmail, shouldResend = false)

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body()!!.uid shouldBe acceptedInvitation.uid
            response.body()!!.status shouldBe InvitationStatus.PENDING.value
            response.body()!!.emailSent shouldBe true

            coVerify(exactly = 1) {
                emailService.sendEmail(match<SendEmailDto> { it.to == testEmail })
            }
        }

        "should create separate invitation when email is already invited to another account" {
            val testEmail = "other-account-invite@example.com"
            val otherAccountInvitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000009",
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003",
                accountName = "Other Account",
                roleUids = listOf("other-role")
            ).apply {
                status = InvitationStatus.CANCELLED
            }
            invitationsRepository.save(otherAccountInvitation)

            val createRequest = CreateInvitationRequestDto(email = testEmail, roleUids = listOf("my-role"))

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body()!!.uid shouldNotBe otherAccountInvitation.uid
            response.body()!!.accountUid shouldBe "00000000-0000-0000-0000-000000000002"
            response.body()!!.roleUids shouldBe listOf("my-role")
            response.body()!!.emailSent shouldBe true

            // The other account's invitation must stay untouched
            val untouched = invitationsRepository.findOneByUid(otherAccountInvitation.uid)!!
            untouched.accountUid shouldBe "00000000-0000-0000-0000-000000000009"
            untouched.accountName shouldBe "Other Account"
            untouched.roleUids shouldBe listOf("other-role")
            untouched.status shouldBe InvitationStatus.CANCELLED

            coVerify(exactly = 1) {
                emailService.sendEmail(match<SendEmailDto> { it.to == testEmail })
            }
        }

        "should resend own invitation when the same email is also invited to another account" {
            val testEmail = "shared-email-invite@example.com"
            val otherAccountInvitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000009",
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            ).apply {
                status = InvitationStatus.ACCEPTED
            }
            invitationsRepository.save(otherAccountInvitation)

            val ownInvitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            ).apply {
                status = InvitationStatus.CANCELLED
            }
            invitationsRepository.save(ownInvitation)

            val createRequest = CreateInvitationRequestDto(email = testEmail)

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body()!!.uid shouldBe ownInvitation.uid
            response.body()!!.status shouldBe InvitationStatus.PENDING.value

            invitationsRepository.findOneByUid(otherAccountInvitation.uid)!!.status shouldBe InvitationStatus.ACCEPTED
        }

        "should reuse existing invitation when email differs only by case" {
            val existingInvitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = "mixed.case@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            invitationsRepository.save(existingInvitation)

            val createRequest = CreateInvitationRequestDto(email = "Mixed.Case@Example.com")

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body()!!.uid shouldBe existingInvitation.uid
            response.body()!!.email shouldBe "mixed.case@example.com"
        }

        "should list invitations with API_TOKEN" {
            // Given
            val accountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            val invitation1 = Invitation.create(
                accountUid = accountUid.toString(),
                email = "api-token-test1@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            val invitation2 = Invitation.create(
                accountUid = accountUid.toString(),
                email = "api-token-test2@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            invitationsRepository.save(invitation1)
            invitationsRepository.save(invitation2)

            // When - list invitations with API_TOKEN
            val request = HttpRequest.GET<Any>("/v1/invitations?accountUid=$accountUid")
                .header(HttpHeaders.AUTHORIZATION, "Bearer test-api-token-12345")
            val response = client.toBlocking().exchange(request, InvitationListResponseDto::class.java)

            // Then
            response.status shouldBe HttpStatus.OK
            response.body() shouldNotBe null
            val items = response.body()!!.items
            items.size shouldBeGreaterThan 0
            items.forSome { it.uid shouldBe invitation1.uid }
            items.forSome { it.uid shouldBe invitation2.uid }
        }

        "should list invitations with API_TOKEN and filter by email" {
            // Given
            val accountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
            val testEmail = "api-token-filter@example.com"
            val invitation = Invitation.create(
                accountUid = accountUid.toString(),
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            invitationsRepository.save(invitation)

            // When - list invitations with API_TOKEN and filter by email
            val request = HttpRequest.GET<Any>("/v1/invitations?accountUid=$accountUid&email=$testEmail")
                .header(HttpHeaders.AUTHORIZATION, "Bearer test-api-token-12345")
            val response = client.toBlocking().exchange(request, InvitationListResponseDto::class.java)

            // Then
            response.status shouldBe HttpStatus.OK
            response.body() shouldNotBe null
            val items = response.body()!!.items
            items.size shouldBeGreaterThan 0
            items.forAll { it.email shouldBe testEmail }
            items.map { it.uid } shouldContain invitation.uid
        }

        "should accept invitation with API_TOKEN" {
            // Given
            val invitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = "api-token-accept@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            invitationsRepository.save(invitation)

            // When - accept invitation with API_TOKEN
            val request = HttpRequest.POST("/v1/invitations/${invitation.uid}/accept", null)
                .header(HttpHeaders.AUTHORIZATION, "Bearer test-api-token-12345")
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            // Then
            response.status shouldBe HttpStatus.OK
            response.body() shouldNotBe null
            response.body()!!.status shouldBe "ACCEPTED"
            response.body()!!.uid shouldBe invitation.uid
        }

        "should return 401 when accepting invitation with wrong API_TOKEN" {
            // Given
            val invitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = "no-token-accept@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            invitationsRepository.save(invitation)

            // When - accept invitation without API_TOKEN
            val request = HttpRequest.POST("/v1/invitations/${invitation.uid}/accept", null)
                .header("Authorization", "Bearer wrong-token")
            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(request, InvitationResponseDto::class.java)
            }

            // Then
            exception.status shouldBe HttpStatus.UNAUTHORIZED
        }

        "should return 401 when accepting invitation with missing Authorization header" {
            // Given
            val invitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = "missing-header-accept@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000003"
            )
            invitationsRepository.save(invitation)

            // When - accept invitation without Authorization header
            val request = HttpRequest.POST("/v1/invitations/${invitation.uid}/accept", null)
            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(request, InvitationResponseDto::class.java)
            }

            // Then
            exception.status shouldBe HttpStatus.UNAUTHORIZED
        }

        "should create invite with roleUids successfully" {
            val roleUids = listOf("role-1", "role-2", "role-3")
            val createRequest = CreateInvitationRequestDto(
                email = "test-with-roles@example.com",
                roleUids = roleUids
            )

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null
            response.body()!!.email shouldBe "test-with-roles@example.com"
            response.body()!!.roleUids shouldBe roleUids

            // Verify email was sent for new invitation
            coVerify(exactly = 1) {
                emailService.sendEmail(
                    match<SendEmailDto> {
                        it.to == "test-with-roles@example.com" &&
                        it.templateName == TemplateName.INVITATION &&
                        it.templateParams.containsKey("organizationName") &&
                        it.templateParams.containsKey("invitationLink")
                    }
                )
            }

            // Verify invitation was saved with roleUids
            val savedInvitation = invitationsRepository.findOneByEmailAndStatus(
                "test-with-roles@example.com",
                "00000000-0000-0000-0000-000000000002",
                InvitationStatus.PENDING
            )
            savedInvitation shouldNotBe null
            savedInvitation!!.roleUids shouldBe roleUids
        }

        "should return redirectTo in response when set" {
            val redirectTo = "https://example.com/after-accept"
            val createRequest = CreateInvitationRequestDto(
                email = "redirect-response@example.com",
                redirectTo = redirectTo
            )

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null
            response.body()!!.redirectTo shouldBe redirectTo
        }

        "should update redirectTo on resend when provided" {
            val initialRedirectTo = "https://example.com/initial"
            val updatedRedirectTo = "https://example.com/updated"
            val testEmail = "redirect-resend@example.com"
            val existingInvitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003",
                redirectTo = initialRedirectTo
            )
            invitationsRepository.save(existingInvitation)

            val createRequest = CreateInvitationRequestDto(
                email = testEmail,
                shouldResend = true,
                redirectTo = updatedRedirectTo
            )

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null
            response.body()!!.redirectTo shouldBe updatedRedirectTo

            val updatedInvitation = invitationsRepository.findOneByUid(existingInvitation.uid)
            updatedInvitation shouldNotBe null
            updatedInvitation!!.redirectTo shouldBe updatedRedirectTo
        }

        "should keep redirectTo on resend when not provided" {
            val initialRedirectTo = "https://example.com/keep"
            val testEmail = "redirect-resend-keep@example.com"
            val existingInvitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = testEmail,
                invitedByUid = "00000000-0000-0000-0000-000000000003",
                redirectTo = initialRedirectTo
            )
            invitationsRepository.save(existingInvitation)

            val createRequest = CreateInvitationRequestDto(
                email = testEmail,
                shouldResend = true
            )

            val request = HttpRequest.POST("/v1/invitations", createRequest)
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.CREATED
            response.body() shouldNotBe null
            response.body()!!.redirectTo shouldBe initialRedirectTo

            val updatedInvitation = invitationsRepository.findOneByUid(existingInvitation.uid)
            updatedInvitation shouldNotBe null
            updatedInvitation!!.redirectTo shouldBe initialRedirectTo
        }

        "should return invitation with roleUids when listing" {
            val roleUids = listOf("role-1", "role-2")
            val invitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = "list-with-roles@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000003",
                roleUids = roleUids
            )
            invitationsRepository.save(invitation)

            val request = HttpRequest.GET<Any>("/v1/invitations")
            val response = client.toBlocking().exchange(request, InvitationListResponseDto::class.java)

            response.status shouldBe HttpStatus.OK
            response.body() shouldNotBe null
            response.body()!!.items.size shouldBeGreaterThan 0
            response.body()!!.items.forAtLeastOne { invitationResponse -> 
                invitationResponse.uid shouldBe invitation.uid
                invitationResponse.roleUids shouldBe roleUids
            }
        }

        "should accept invitation and preserve roleUids" {
            val roleUids = listOf("role-1", "role-2", "role-3")
            val invitation = Invitation.create(
                accountUid = "00000000-0000-0000-0000-000000000002",
                email = "accept-with-roles@example.com",
                invitedByUid = "00000000-0000-0000-0000-000000000003",
                roleUids = roleUids
            )
            invitationsRepository.save(invitation)

            val request = HttpRequest.POST("/v1/invitations/${invitation.uid}/accept", null)
                .header("Authorization", "Bearer test-api-token-12345")
            val response = client.toBlocking().exchange(request, InvitationResponseDto::class.java)

            response.status shouldBe HttpStatus.OK
            response.body() shouldNotBe null
            response.body()!!.status shouldBe "ACCEPTED"
            response.body()!!.roleUids shouldBe roleUids
        }

        "should invite a registered user with a portal link and a warning" {
            val email = "registered-invitee@example.com"
            coEvery { cloudApiClient.existsByEmail(UserExistsRequestDto(email)) } returns UserExistsResponseDto(exists = true)

            val response = client.toBlocking().exchange(
                HttpRequest.POST("/v1/invitations", CreateInvitationRequestDto(email = email)),
                InvitationResponseDto::class.java,
            )

            response.status shouldBe HttpStatus.CREATED
            val uid = response.body()!!.uid
            coVerify(exactly = 1) {
                emailService.sendEmail(
                    match<SendEmailDto> {
                        it.to == email &&
                        it.templateParams["invitationLink"] == "${portalUrl.trimEnd('/')}/invitations/$uid" &&
                        it.templateParams["registeredUser"] == "true"
                    }
                )
            }
        }

        "should not warn a new user about losing data" {
            val email = "new-invitee-no-warning@example.com"

            client.toBlocking().exchange(
                HttpRequest.POST("/v1/invitations", CreateInvitationRequestDto(email = email)),
                InvitationResponseDto::class.java,
            )

            coVerify(exactly = 1) {
                emailService.sendEmail(
                    match<SendEmailDto> { it.to == email && !it.templateParams.containsKey("registeredUser") }
                )
            }
        }

        "should let the invited user read their invitation in another account" {
            val invitation = Invitation.create(
                accountUid = UUID.randomUUID().toString(),
                email = "reader@example.com",
                invitedByUid = UUID.randomUUID().toString(),
                accountName = "Target Org",
            )
            invitationsRepository.save(invitation)
            every { userSecurityContext.getCurrentUserEmail() } returns "reader@example.com"

            val response = client.toBlocking().exchange(
                HttpRequest.GET<Any>("/v1/invitations/${invitation.uid}"),
                InvitationResponseDto::class.java,
            )

            response.status shouldBe HttpStatus.OK
            response.body()!!.accountName shouldBe "Target Org"
        }

        "should forbid reading an invitation of another account sent to another email" {
            val invitation = Invitation.create(
                accountUid = UUID.randomUUID().toString(),
                email = "not-me@example.com",
                invitedByUid = UUID.randomUUID().toString(),
            )
            invitationsRepository.save(invitation)
            every { userSecurityContext.getCurrentUserEmail() } returns "reader@example.com"

            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(
                    HttpRequest.GET<Any>("/v1/invitations/${invitation.uid}"),
                    InvitationResponseDto::class.java,
                )
            }

            exception.status shouldBe HttpStatus.FORBIDDEN
        }

        "should move the invited user into the account when they join" {
            val roleUids = listOf(UUID.randomUUID().toString())
            val invitation = Invitation.create(
                accountUid = UUID.randomUUID().toString(),
                email = "joiner@example.com",
                invitedByUid = UUID.randomUUID().toString(),
                roleUids = roleUids,
            )
            invitationsRepository.save(invitation)
            every { userSecurityContext.getCurrentUserEmail() } returns "Joiner@Example.com"

            val response = client.toBlocking().exchange(
                HttpRequest.POST("/v1/invitations/${invitation.uid}/join", ""),
                InvitationResponseDto::class.java,
            )

            response.status shouldBe HttpStatus.OK
            response.body()!!.status shouldBe "ACCEPTED"
            coVerify(exactly = 1) {
                usersApiClient.moveUserToAccount(
                    UUID.fromString("00000000-0000-0000-0000-000000000001"),
                    MoveUserToAccountRequestDto(invitation.accountUid, roleUids),
                    "Bearer test-api-token-12345",
                )
            }
        }

        "should forbid joining with an invitation sent to another email" {
            val invitation = Invitation.create(
                accountUid = UUID.randomUUID().toString(),
                email = "someone-else@example.com",
                invitedByUid = UUID.randomUUID().toString(),
            )
            invitationsRepository.save(invitation)
            every { userSecurityContext.getCurrentUserEmail() } returns "intruder@example.com"

            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(
                    HttpRequest.POST("/v1/invitations/${invitation.uid}/join", ""),
                    InvitationResponseDto::class.java,
                )
            }

            exception.status shouldBe HttpStatus.FORBIDDEN
            invitationsRepository.findOneByUid(invitation.uid)!!.status shouldBe InvitationStatus.PENDING
            coVerify(exactly = 0) { usersApiClient.moveUserToAccount(any(), any(), any()) }
        }

        "should not join with a cancelled invitation" {
            val invitation = Invitation.create(
                accountUid = UUID.randomUUID().toString(),
                email = "cancelled-joiner@example.com",
                invitedByUid = UUID.randomUUID().toString(),
            )
            invitation.status = InvitationStatus.CANCELLED
            invitationsRepository.save(invitation)
            every { userSecurityContext.getCurrentUserEmail() } returns "cancelled-joiner@example.com"

            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(
                    HttpRequest.POST("/v1/invitations/${invitation.uid}/join", ""),
                    InvitationResponseDto::class.java,
                )
            }

            exception.status shouldBe HttpStatus.BAD_REQUEST
            coVerify(exactly = 0) { usersApiClient.moveUserToAccount(any(), any(), any()) }
        }
    }
}
