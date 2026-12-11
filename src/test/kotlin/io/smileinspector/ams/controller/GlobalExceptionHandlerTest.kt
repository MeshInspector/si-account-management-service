package io.smileinspector.ams.controller

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.micronaut.context.env.Environment
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest

@MicronautTest(transactional = false, environments = [Environment.TEST])
class GlobalExceptionHandlerTest(@Client("/") val client: HttpClient) : StringSpec() {

    init {
        "returns 404 for unknown route" {
            val exception = shouldThrow<HttpClientResponseException> {
                client.toBlocking().exchange(HttpRequest.GET<Any>("/definitely-not-a-route"), String::class.java)
            }

            exception.status shouldBe HttpStatus.NOT_FOUND
        }
    }
}
