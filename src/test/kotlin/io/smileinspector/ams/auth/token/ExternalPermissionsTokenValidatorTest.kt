package io.smileinspector.ams.auth.token

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.micronaut.http.HttpRequest
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.smileinspector.ams.client.CloudApiClient
import io.smileinspector.ams.controller.internal.HEALTH_CHECK_PATH
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.reactive.asFlow

class ExternalPermissionsTokenValidatorTest : StringSpec({

    val cloudApiClient = mockk<CloudApiClient>()
    val validator = ExternalPermissionsTokenValidator(cloudApiClient)

    beforeTest {
        coEvery { cloudApiClient.fetchPermissions(any()) } throws RuntimeException("users-api is down")
    }

    "does not resolve permissions for the health check" {
        val authentications = validator.validateToken("pt-probe", HttpRequest.GET<Any>(HEALTH_CHECK_PATH)).asFlow().toList()

        authentications.shouldBeEmpty()
        coVerify(exactly = 0) { cloudApiClient.fetchPermissions(any()) }
    }

    "resolves permissions for any other path" {
        validator.validateToken("pt-probe", HttpRequest.GET<Any>("$HEALTH_CHECK_PATH/other")).asFlow().toList()

        coVerify(exactly = 1) { cloudApiClient.fetchPermissions("Bearer pt-probe") }
    }
})
