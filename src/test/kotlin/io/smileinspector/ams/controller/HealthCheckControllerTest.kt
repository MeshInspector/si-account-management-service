package io.smileinspector.ams.controller

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.micronaut.context.env.Environment
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.smileinspector.ams.config.DynamoDbTestContainer
import io.smileinspector.ams.dto.HealthCheckResponseDto
import io.smileinspector.ams.repository.TestInvitationsRepository
import kotlin.jvm.java

@MicronautTest(transactional = false, environments = [Environment.TEST])
class HealthCheckControllerTest(
    @Client("/") val client: HttpClient,
    private val testInvitationsRepository: TestInvitationsRepository,
) : StringSpec() {

    companion object {
        private val dynamoDBContainer = DynamoDbTestContainer()

        init {
            dynamoDBContainer.start()
        }
    }

    init {
        "returns OK to /status" {
            val response = client.toBlocking().exchange("/status", HealthCheckResponseDto::class.java)
            val body = response.body()

            response.status() shouldBe HttpStatus.OK
            body.status shouldBe "UP"
            body.message shouldBe "OK"
            body.application shouldBe "account-management-service"
        }

        "returns UP to /v1/account/health when the database answers" {
            testInvitationsRepository.createTables()

            val response = client.toBlocking().exchange("/v1/account/health", HealthCheckResponseDto::class.java)

            response.status() shouldBe HttpStatus.OK
            response.body().status shouldBe "UP"
        }
    }
}
