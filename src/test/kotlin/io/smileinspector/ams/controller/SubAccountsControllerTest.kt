package io.smileinspector.ams.controller

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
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
import io.smileinspector.ams.client.AccountsApiClient
import io.smileinspector.ams.client.BillingApiClient
import io.smileinspector.ams.client.CloudApiClient
import io.smileinspector.ams.client.dto.AccountDto
import io.smileinspector.ams.client.dto.CreateAccountRequestDto
import io.smileinspector.ams.client.dto.RoleDto
import io.smileinspector.ams.client.dto.RoleListResponseDto
import io.smileinspector.ams.client.dto.UserExistsRequestDto
import io.smileinspector.ams.client.dto.UserExistsResponseDto
import io.smileinspector.ams.config.DynamoDbTestContainer
import io.smileinspector.ams.dto.CreateSubAccountRequestDto
import io.smileinspector.ams.dto.SendEmailDto
import io.smileinspector.ams.dto.SubAccountResponseDto
import io.smileinspector.ams.entity.AccountRegion
import io.smileinspector.ams.entity.RegionSettings
import io.smileinspector.ams.repository.AccountRegionRepository
import io.smileinspector.ams.repository.TestInvitationsRepository
import io.smileinspector.ams.service.EmailService
import java.util.UUID

@MicronautTest
class SubAccountsControllerTest(
    @Client("/") private val client: HttpClient,
    private val testInvitationsRepository: TestInvitationsRepository,
    private val userSecurityContext: UserSecurityContext,
    private val cloudApiClient: CloudApiClient,
    private val accountsApiClient: AccountsApiClient,
    private val billingApiClient: BillingApiClient,
    private val emailService: EmailService,
    private val accountRegionRepository: AccountRegionRepository,
) : StringSpec() {

    companion object {
        private val dynamoDBContainer = DynamoDbTestContainer()

        init {
            dynamoDBContainer.start()
        }
    }

    private val parentAccountUid = UUID.randomUUID()
    private val subAccountUid = UUID.randomUUID()
    private val adminRoleUid = UUID.randomUUID()
    private val ownerRoleUid = UUID.randomUUID()
    private val technicianRoleUid = UUID.randomUUID()

    private fun createSubAccount(request: CreateSubAccountRequestDto) =
        client.toBlocking().exchange(HttpRequest.POST("/v1/sub-accounts", request), SubAccountResponseDto::class.java)

    init {
        beforeTest {
            clearAllMocks(answers = false, recordedCalls = true)
            testInvitationsRepository.createTables()
            every { userSecurityContext.getCurrentUserUid() } returns UUID.randomUUID()
            every { userSecurityContext.getAccountUid() } returns parentAccountUid
            coEvery { accountRegionRepository.findByAccountUid(any()) } returns null
            coEvery { accountRegionRepository.findAllRegionSettings() } returns listOf(
                RegionSettings(region = "us-east-1", name = "US", isPublic = true),
                RegionSettings(region = "ap-south-1", name = "Asia", isPublic = false),
                RegionSettings(region = "custom-minio", name = null, isPublic = false),
            )
            coEvery { cloudApiClient.existsByEmail(any()) } returns UserExistsResponseDto(exists = false)
            coEvery { accountsApiClient.createAccount(any()) } returns
                AccountDto(uid = subAccountUid, accountName = "Smile Clinic", appName = "SMILEINSPECTOR")
            coEvery { billingApiClient.createProfile(any(), any(), any()) } returns Unit
            coEvery { cloudApiClient.fetchAccountRoles(subAccountUid, any()) } returns RoleListResponseDto(
                listOf(
                    RoleDto(uid = adminRoleUid, name = "Account Administrator"),
                    RoleDto(uid = ownerRoleUid, name = "Account Owner"),
                    RoleDto(uid = technicianRoleUid, name = "Technician"),
                    RoleDto(uid = UUID.randomUUID(), name = "Viewer"),
                )
            )
        }

        "creates the sub-account, an empty billing profile and invites every email with the three roles" {
            val response = createSubAccount(
                CreateSubAccountRequestDto(
                    accountName = "  Smile Clinic ",
                    emails = listOf("Doc@Example.com", "nurse@example.com", "doc@example.com"),
                )
            )

            response.status shouldBe HttpStatus.CREATED
            val body = response.body()!!
            body.accountUid shouldBe subAccountUid
            body.billingProfileCreated shouldBe true
            body.invitations.map { it.email } shouldContainExactly listOf("doc@example.com", "nurse@example.com")
            body.invitations.forEach {
                it.accountUid shouldBe subAccountUid.toString()
                it.accountName shouldBe "Smile Clinic"
                it.roleUids shouldContainExactlyInAnyOrder
                    listOf(adminRoleUid, ownerRoleUid, technicianRoleUid).map(UUID::toString)
            }
            coVerify(exactly = 1) {
                accountsApiClient.createAccount(CreateAccountRequestDto("Smile Clinic", "SMILEINSPECTOR"))
            }
            coVerify(exactly = 1) { billingApiClient.createProfile(subAccountUid, false, "Bearer test-api-token-12345") }
            coVerify(exactly = 2) { emailService.sendEmail(any<SendEmailDto>()) }
        }

        "creates nothing when one of the emails already belongs to a user" {
            coEvery { cloudApiClient.existsByEmail(UserExistsRequestDto("taken@example.com")) } returns
                UserExistsResponseDto(exists = true)

            val exception = shouldThrow<HttpClientResponseException> {
                createSubAccount(
                    CreateSubAccountRequestDto(accountName = "Clinic", emails = listOf("new@example.com", "taken@example.com"))
                )
            }

            exception.status shouldBe HttpStatus.CONFLICT
            coVerify(exactly = 0) { accountsApiClient.createAccount(any()) }
            coVerify(exactly = 0) { emailService.sendEmail(any<SendEmailDto>()) }
        }

        "still sends invitations when the billing profile cannot be created" {
            coEvery { billingApiClient.createProfile(any(), any(), any()) } throws RuntimeException("billing is down")

            val response = createSubAccount(
                CreateSubAccountRequestDto(accountName = "Clinic", emails = listOf("billing-down@example.com"))
            )

            response.status shouldBe HttpStatus.CREATED
            response.body()!!.billingProfileCreated shouldBe false
            response.body()!!.invitations.size shouldBe 1
        }

        "saves the sub-account region with the requested default region and a copy of parent hidden regions" {
            coEvery { accountRegionRepository.findByAccountUid(parentAccountUid) } returns
                AccountRegion(parentAccountUid.toString(), "us-east-1", setOf("ap-south-1"), setOf("us-east-1"))

            val response = createSubAccount(
                CreateSubAccountRequestDto(accountName = "Clinic", emails = listOf("region@example.com"), defaultRegion = "ap-south-1")
            )

            response.status shouldBe HttpStatus.CREATED
            response.body()!!.defaultRegion shouldBe "ap-south-1"
            coVerify(exactly = 1) {
                accountRegionRepository.save(
                    AccountRegion(subAccountUid.toString(), "ap-south-1", setOf("ap-south-1"), setOf("us-east-1", "ap-south-1"))
                )
            }
        }

        "saves the sub-account region with the parent default region when none is requested" {
            coEvery { accountRegionRepository.findByAccountUid(parentAccountUid) } returns
                AccountRegion(parentAccountUid.toString(), "ap-south-1", setOf("custom-minio"))

            val response = createSubAccount(
                CreateSubAccountRequestDto(accountName = "Clinic", emails = listOf("no-region@example.com"))
            )

            response.body()!!.defaultRegion shouldBe "ap-south-1"
            coVerify(exactly = 1) {
                accountRegionRepository.save(AccountRegion(subAccountUid.toString(), "ap-south-1", setOf("custom-minio", "ap-south-1")))
            }
        }

        "uses the config default region and no regions when the parent has no region row" {
            val response = createSubAccount(
                CreateSubAccountRequestDto(accountName = "Clinic", emails = listOf("no-parent-row@example.com"))
            )

            response.body()!!.defaultRegion shouldBe "us-east-1"
            coVerify(exactly = 1) {
                accountRegionRepository.save(AccountRegion(subAccountUid.toString(), "us-east-1", emptySet()))
            }
        }

        "creates nothing when the requested region is not available to the parent" {
            val exception = shouldThrow<HttpClientResponseException> {
                createSubAccount(
                    CreateSubAccountRequestDto(accountName = "Clinic", emails = listOf("hidden@example.com"), defaultRegion = "ap-south-1")
                )
            }

            exception.status shouldBe HttpStatus.BAD_REQUEST
            coVerify(exactly = 0) { accountsApiClient.createAccount(any()) }
        }

        "saves exactly the requested enabled regions and only the hidden ones among them" {
            coEvery { accountRegionRepository.findByAccountUid(parentAccountUid) } returns
                AccountRegion(parentAccountUid.toString(), "us-east-1", setOf("ap-south-1", "custom-minio"))

            val response = createSubAccount(
                CreateSubAccountRequestDto(
                    accountName = "Clinic",
                    emails = listOf("enabled@example.com"),
                    defaultRegion = "ap-south-1",
                    enabledRegions = listOf("us-east-1", "ap-south-1"),
                )
            )

            response.status shouldBe HttpStatus.CREATED
            response.body()!!.defaultRegion shouldBe "ap-south-1"
            response.body()!!.enabledRegions shouldBe listOf("us-east-1", "ap-south-1")
            coVerify(exactly = 1) {
                accountRegionRepository.save(
                    AccountRegion(subAccountUid.toString(), "ap-south-1", setOf("ap-south-1"), setOf("us-east-1", "ap-south-1"))
                )
            }
        }

        "derives the default from the parent default or the first enabled region" {
            coEvery { accountRegionRepository.findByAccountUid(parentAccountUid) } returns
                AccountRegion(parentAccountUid.toString(), "custom-minio", setOf("ap-south-1"))

            createSubAccount(
                CreateSubAccountRequestDto(accountName = "Clinic", emails = listOf("first@example.com"), enabledRegions = listOf("us-east-1", "ap-south-1"))
            ).body()!!.defaultRegion shouldBe "us-east-1"
            createSubAccount(
                CreateSubAccountRequestDto(accountName = "Clinic", emails = listOf("parent@example.com"), enabledRegions = listOf("ap-south-1", "custom-minio"))
            ).body()!!.defaultRegion shouldBe "custom-minio"
        }

        "creates nothing when enabled regions are invalid" {
            coEvery { accountRegionRepository.findByAccountUid(parentAccountUid) } returns
                AccountRegion(parentAccountUid.toString(), "us-east-1", setOf("ap-south-1"))

            listOf(
                CreateSubAccountRequestDto(accountName = "Clinic", emails = listOf("a@example.com"), enabledRegions = emptyList()),
                CreateSubAccountRequestDto(
                    accountName = "Clinic", emails = listOf("b@example.com"), defaultRegion = "ap-south-1", enabledRegions = listOf("us-east-1")
                ),
                CreateSubAccountRequestDto(accountName = "Clinic", emails = listOf("c@example.com"), enabledRegions = listOf("us-east-1", "custom-minio")),
                CreateSubAccountRequestDto(accountName = "Clinic", emails = listOf("d@example.com"), enabledRegions = listOf("unknown-region")),
            ).forEach { request ->
                val exception = shouldThrow<HttpClientResponseException> { createSubAccount(request) }
                exception.status shouldBe HttpStatus.BAD_REQUEST
            }
            coVerify(exactly = 0) { accountsApiClient.createAccount(any()) }
        }

        "still onboards when the sub-account region cannot be saved" {
            coEvery { accountRegionRepository.save(any()) } throws RuntimeException("dynamodb is down")

            val response = createSubAccount(
                CreateSubAccountRequestDto(accountName = "Clinic", emails = listOf("region-down@example.com"))
            )

            response.status shouldBe HttpStatus.CREATED
            response.body()!!.defaultRegion shouldBe null
            response.body()!!.enabledRegions shouldBe null
            coEvery { accountRegionRepository.save(any()) } returns Unit
        }

        "rejects an invalid email" {
            val exception = shouldThrow<HttpClientResponseException> {
                createSubAccount(CreateSubAccountRequestDto(accountName = "Clinic", emails = listOf("not-an-email")))
            }

            exception.status shouldBe HttpStatus.BAD_REQUEST
            coVerify(exactly = 0) { accountsApiClient.createAccount(any()) }
        }

        "rejects an empty email list" {
            val exception = shouldThrow<HttpClientResponseException> {
                createSubAccount(CreateSubAccountRequestDto(accountName = "Clinic", emails = emptyList()))
            }

            exception.status shouldBe HttpStatus.BAD_REQUEST
        }

        "rejects more than 10 emails" {
            val emails = (1..11).map { "member$it@example.com" }

            val exception = shouldThrow<HttpClientResponseException> {
                createSubAccount(CreateSubAccountRequestDto(accountName = "Clinic", emails = emails))
            }

            exception.status shouldBe HttpStatus.BAD_REQUEST
            coVerify(exactly = 0) { accountsApiClient.createAccount(any()) }
        }
    }
}
