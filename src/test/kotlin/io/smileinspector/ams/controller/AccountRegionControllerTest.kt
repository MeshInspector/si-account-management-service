package io.smileinspector.ams.controller

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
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
import io.smileinspector.ams.auth.permission.Permission
import io.smileinspector.ams.client.CloudApiClient
import io.smileinspector.ams.client.dto.AccountDto
import io.smileinspector.ams.dto.AccountRegionsResponseDto
import io.smileinspector.ams.dto.UpdateAccountRegionsRequestDto
import io.smileinspector.ams.entity.AccountRegion
import io.smileinspector.ams.entity.RegionSettings
import io.smileinspector.ams.repository.AccountRegionRepository
import java.util.UUID

@MicronautTest
class AccountRegionControllerTest(
    @Client("/") private val client: HttpClient,
    private val userSecurityContext: UserSecurityContext,
    private val accountRegionRepository: AccountRegionRepository,
    private val cloudApiClient: CloudApiClient,
) : StringSpec() {

    private val testAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val otherAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000003")
    private val subAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000004")

    private fun put(path: String, region: String, enabledRegions: Set<String>? = null) = client.toBlocking().exchange(
        HttpRequest.PUT(path, UpdateAccountRegionsRequestDto(defaultRegion = region, enabledRegions = enabledRegions)),
        AccountRegionsResponseDto::class.java,
    )

    init {
        beforeTest {
            clearAllMocks(answers = false, recordedCalls = true)
            every { userSecurityContext.getAccountUid() } returns testAccountUid
            every { userSecurityContext.hasRootPermission() } returns false
            every { userSecurityContext.hasPermission(any()) } returns false
            every { userSecurityContext.hasPermission(Permission.MANAGE_REGIONS) } returns true
            coEvery { accountRegionRepository.findByAccountUid(any()) } returns null
            coEvery { accountRegionRepository.findAllRegionSettings() } returns listOf(
                RegionSettings(region = "us-east-1", name = "US", isPublic = true),
                RegionSettings(region = "eu-central-1", name = "EU", isPublic = true),
                RegionSettings(region = "custom-minio", name = null, isPublic = false),
                RegionSettings(region = "ap-south-1", name = "Asia", isPublic = false),
            )
            coEvery { cloudApiClient.fetchAccount(subAccountUid) } returns
                AccountDto(uid = subAccountUid, accountName = "Sub", appName = "SMILEINSPECTOR", parentAccountUid = testAccountUid)
            coEvery { cloudApiClient.fetchAccount(otherAccountUid) } returns
                AccountDto(uid = otherAccountUid, accountName = "Other", appName = "SMILEINSPECTOR", parentAccountUid = UUID.randomUUID())
        }

        "GET /v1/account-regions/current should merge public and own regions sorted by name and enable only the default one" {
            coEvery { accountRegionRepository.findByAccountUid(testAccountUid) } returns AccountRegion(
                accountUid = testAccountUid.toString(),
                defaultRegion = "custom-minio",
                hiddenRegions = setOf("unknown-region"),
            )

            val body = client.toBlocking().retrieve(HttpRequest.GET<Any>("/v1/account-regions/current"))

            body shouldBe """{"defaultRegion":"custom-minio","regions":[""" +
                """{"region":"eu-central-1","name":"EU","isDefault":false,"isEnabled":false},""" +
                """{"region":"us-east-1","name":"US","isDefault":false,"isEnabled":false},""" +
                """{"region":"custom-minio","name":"custom-minio","isDefault":true,"isEnabled":true}],"mirroredRegions":{}}"""
        }

        "GET /v1/account-regions/current should return the mirrored regions of the account" {
            coEvery { accountRegionRepository.findByAccountUid(testAccountUid) } returns AccountRegion(
                accountUid = testAccountUid.toString(),
                defaultRegion = "us-east-1",
                mirroredRegions = mapOf("us-east-1" to "mirror.example"),
            )

            val response = client.toBlocking().retrieve(
                HttpRequest.GET<Any>("/v1/account-regions/current"),
                AccountRegionsResponseDto::class.java,
            )

            response.mirroredRegions shouldBe mapOf("us-east-1" to "mirror.example")
        }

        "GET /v1/account-regions/current should hide non-public regions the account does not have" {
            coEvery { accountRegionRepository.findByAccountUid(testAccountUid) } returns AccountRegion(
                accountUid = testAccountUid.toString(),
                defaultRegion = "eu-central-1",
                hiddenRegions = setOf("ap-south-1"),
            )

            val body = client.toBlocking().retrieve(HttpRequest.GET<Any>("/v1/account-regions/current"))

            body shouldBe """{"defaultRegion":"eu-central-1","regions":[""" +
                """{"region":"ap-south-1","name":"Asia","isDefault":false,"isEnabled":false},""" +
                """{"region":"eu-central-1","name":"EU","isDefault":true,"isEnabled":true},""" +
                """{"region":"us-east-1","name":"US","isDefault":false,"isEnabled":false}],"mirroredRegions":{}}"""
        }

        "GET /v1/account-regions/{accountUid} should enable only the config default region when account has no row" {
            every { userSecurityContext.hasRootPermission() } returns true

            val body = client.toBlocking().retrieve(HttpRequest.GET<Any>("/v1/account-regions/$otherAccountUid"))

            body shouldBe """{"defaultRegion":"us-east-1","regions":[""" +
                """{"region":"eu-central-1","name":"EU","isDefault":false,"isEnabled":false},""" +
                """{"region":"us-east-1","name":"US","isDefault":true,"isEnabled":true}],"mirroredRegions":{}}"""
        }

        "GET /v1/account-regions/current should mark enabled regions and always enable the default one" {
            coEvery { accountRegionRepository.findByAccountUid(testAccountUid) } returns AccountRegion(
                accountUid = testAccountUid.toString(),
                defaultRegion = "eu-central-1",
                hiddenRegions = setOf("ap-south-1"),
                enabledRegions = setOf("ap-south-1"),
            )

            val body = client.toBlocking().retrieve(HttpRequest.GET<Any>("/v1/account-regions/current"))

            body shouldBe """{"defaultRegion":"eu-central-1","regions":[""" +
                """{"region":"ap-south-1","name":"Asia","isDefault":false,"isEnabled":true},""" +
                """{"region":"eu-central-1","name":"EU","isDefault":true,"isEnabled":true},""" +
                """{"region":"us-east-1","name":"US","isDefault":false,"isEnabled":false}],"mirroredRegions":{}}"""
        }

        "PUT /v1/account-regions/current should set default region, keep account regions and add default to enabled" {
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true
            coEvery { accountRegionRepository.findByAccountUid(testAccountUid) } returns AccountRegion(
                accountUid = testAccountUid.toString(),
                defaultRegion = "us-east-1",
                hiddenRegions = setOf("ap-south-1"),
                enabledRegions = setOf("us-east-1"),
            )

            val response = put("/v1/account-regions/current", "eu-central-1")

            response.status shouldBe HttpStatus.OK
            response.body()!!.defaultRegion shouldBe "eu-central-1"
            response.body()!!.regions.map { it.region } shouldBe listOf("ap-south-1", "eu-central-1", "us-east-1")
            coVerify(exactly = 1) {
                accountRegionRepository.save(
                    AccountRegion(testAccountUid.toString(), "eu-central-1", setOf("ap-south-1"), setOf("us-east-1", "eu-central-1"))
                )
            }
        }

        "PUT /v1/account-regions/current should keep the mirrored regions of the account" {
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true
            coEvery { accountRegionRepository.findByAccountUid(testAccountUid) } returns AccountRegion(
                accountUid = testAccountUid.toString(),
                defaultRegion = "us-east-1",
                enabledRegions = setOf("us-east-1"),
                mirroredRegions = mapOf("us-east-1" to "mirror.example"),
            )

            put("/v1/account-regions/current", "eu-central-1")

            coVerify(exactly = 1) {
                accountRegionRepository.save(match { it.mirroredRegions == mapOf("us-east-1" to "mirror.example") })
            }
        }

        "PUT /v1/account-regions/current should save enabled regions" {
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true
            coEvery { accountRegionRepository.findByAccountUid(testAccountUid) } returns AccountRegion(
                accountUid = testAccountUid.toString(),
                defaultRegion = "us-east-1",
                hiddenRegions = setOf("ap-south-1"),
            )

            val response = put("/v1/account-regions/current", "eu-central-1", setOf("eu-central-1", "ap-south-1"))

            response.body()!!.regions.associate { it.region to it.isEnabled } shouldBe
                mapOf("ap-south-1" to true, "eu-central-1" to true, "us-east-1" to false)
            coVerify(exactly = 1) {
                accountRegionRepository.save(
                    AccountRegion(testAccountUid.toString(), "eu-central-1", setOf("ap-south-1"), setOf("eu-central-1", "ap-south-1"))
                )
            }
        }

        "PUT /v1/account-regions/current should return 400 for invalid enabled regions" {
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true

            listOf(
                setOf("us-east-1"),
                emptySet(),
                setOf("eu-central-1", "ap-south-1"),
                setOf("eu-central-1", "unknown-region"),
            ).forEach { enabledRegions ->
                val exception = shouldThrow<HttpClientResponseException> {
                    put("/v1/account-regions/current", "eu-central-1", enabledRegions)
                }
                exception.status shouldBe HttpStatus.BAD_REQUEST
            }
            coVerify(exactly = 0) { accountRegionRepository.save(any()) }
        }

        "PUT /v1/account-regions/current should return 400 when region is not available" {
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true

            listOf("ap-south-1", "unknown-region").forEach { region ->
                val exception = shouldThrow<HttpClientResponseException> { put("/v1/account-regions/current", region) }
                exception.status shouldBe HttpStatus.BAD_REQUEST
            }
            coVerify(exactly = 0) { accountRegionRepository.save(any()) }
        }

        "PUT /v1/account-regions/current should return 403 for an account admin without the manage regions permission" {
            every { userSecurityContext.hasPermission(Permission.ACCOUNT_ADMIN) } returns true
            every { userSecurityContext.hasPermission(Permission.MANAGE_REGIONS) } returns false

            val exception = shouldThrow<HttpClientResponseException> { put("/v1/account-regions/current", "eu-central-1") }

            exception.status shouldBe HttpStatus.FORBIDDEN
            coVerify(exactly = 0) { accountRegionRepository.save(any()) }
        }

        "PUT /v1/account-regions/current should return 403 for a manage regions holder who is not an account admin" {
            val exception = shouldThrow<HttpClientResponseException> { put("/v1/account-regions/current", "eu-central-1") }

            exception.status shouldBe HttpStatus.FORBIDDEN
            coVerify(exactly = 0) { accountRegionRepository.save(any()) }
        }

        "PUT /v1/account-regions/{accountUid} should let a parent pass its hidden region to a sub-account" {
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns true
            coEvery { accountRegionRepository.findByAccountUid(testAccountUid) } returns AccountRegion(
                accountUid = testAccountUid.toString(),
                defaultRegion = "us-east-1",
                hiddenRegions = setOf("ap-south-1"),
            )

            val response = put("/v1/account-regions/$subAccountUid", "ap-south-1")

            response.status shouldBe HttpStatus.OK
            response.body()!!.defaultRegion shouldBe "ap-south-1"
            response.body()!!.regions.single { it.isDefault }.region shouldBe "ap-south-1"
            coVerify(exactly = 1) {
                accountRegionRepository.save(AccountRegion(subAccountUid.toString(), "ap-south-1", setOf("ap-south-1")))
            }
        }

        "PUT /v1/account-regions/{accountUid} should let a parent enable its hidden region for a sub-account" {
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns true
            coEvery { accountRegionRepository.findByAccountUid(testAccountUid) } returns AccountRegion(
                accountUid = testAccountUid.toString(),
                defaultRegion = "us-east-1",
                hiddenRegions = setOf("ap-south-1", "custom-minio"),
            )

            put("/v1/account-regions/$subAccountUid", "us-east-1", setOf("us-east-1", "custom-minio"))

            coVerify(exactly = 1) {
                accountRegionRepository.save(
                    AccountRegion(subAccountUid.toString(), "us-east-1", setOf("custom-minio"), setOf("us-east-1", "custom-minio"))
                )
            }
        }

        "PUT /v1/account-regions/{accountUid} should return 403 for an account that is not a sub-account" {
            every { userSecurityContext.hasPermission(Permission.MANAGE_SUB_ACCOUNTS) } returns true

            val exception = shouldThrow<HttpClientResponseException> {
                put("/v1/account-regions/$otherAccountUid", "eu-central-1")
            }

            exception.status shouldBe HttpStatus.FORBIDDEN
            coVerify(exactly = 0) { accountRegionRepository.save(any()) }
        }
    }
}
