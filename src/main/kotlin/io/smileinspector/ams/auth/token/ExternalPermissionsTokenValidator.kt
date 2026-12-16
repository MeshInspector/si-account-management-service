package io.smileinspector.ams.auth.token

import io.micronaut.core.annotation.NonNull
import io.micronaut.core.annotation.Nullable
import io.micronaut.core.order.Ordered
import io.micronaut.http.HttpRequest
import io.micronaut.security.authentication.Authentication
import io.micronaut.security.token.validator.TokenValidator
import io.smileinspector.ams.auth.context.ACCOUNT_NAME_ATTR
import io.smileinspector.ams.auth.context.ACCOUNT_UID_ATTR
import io.smileinspector.ams.auth.context.REGION_RESTRICTED_ACCESS_ATTR
import io.smileinspector.ams.auth.context.USER_DISABLED_ATTR
import io.smileinspector.ams.auth.context.USER_EMAIL_ATTR
import io.smileinspector.ams.auth.context.USER_UID_ATTR
import io.smileinspector.ams.client.CloudApiClient
import io.smileinspector.ams.client.dto.PermissionsResponseDto
import io.smileinspector.ams.controller.internal.HEALTH_CHECK_PATH
import jakarta.inject.Singleton
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.reactive.asPublisher
import org.reactivestreams.Publisher
import io.github.oshai.kotlinlogging.KotlinLogging

private val logger = KotlinLogging.logger {}

@Singleton
class ExternalPermissionsTokenValidator(
    private val cloudApiClient: CloudApiClient
) : TokenValidator<HttpRequest<*>>, Ordered {

    override fun getOrder(): Int = Ordered.HIGHEST_PRECEDENCE

    override fun validateToken(
        token: @NonNull String,
        request: @Nullable HttpRequest<*>
    ): @NonNull Publisher<Authentication> = flow {
        if (request?.path == HEALTH_CHECK_PATH) return@flow // Do not load UMS on status page
        logger.info { cloudApiClient }
        runCatching { cloudApiClient.fetchPermissions("Bearer $token") }
            .onSuccess { emit(buildAuth(it)) }
            .onFailure { logger.debug(it) { "ExternalPermissionsTokenValidator => External auth failed" } }
    }.asPublisher()

    private fun buildAuth(response: PermissionsResponseDto): Authentication {
        logger.debug { "Building external permissions token" }
        return Authentication.build(
            response.username,
            response.permissions.map { it.permissionCode },
            mapOf(
                USER_UID_ATTR to response.userUid,
                USER_EMAIL_ATTR to response.userEmail,
                USER_DISABLED_ATTR to response.disabled,
                ACCOUNT_UID_ATTR to response.accountUid,
                ACCOUNT_NAME_ATTR to response.accountName,
                REGION_RESTRICTED_ACCESS_ATTR to response.regionRestrictedAccess,
            )
        )
    }
}
