package io.smileinspector.ams.controller.internal

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.http.HttpResponse
import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.Produces
import io.micronaut.security.annotation.Secured
import io.micronaut.security.rules.SecurityRule
import io.smileinspector.ams.dto.HealthCheckResponseDto
import io.smileinspector.ams.repository.InvitationsRepository
import io.swagger.v3.oas.annotations.Hidden
import kotlinx.coroutines.CancellationException

const val HEALTH_CHECK_PATH = "/v1/account/health"

private val logger = KotlinLogging.logger {}

@Controller
@Secured(SecurityRule.IS_ANONYMOUS)
@Hidden
open class HealthCheckController(private val invitationsRepository: InvitationsRepository) {

    @Get("/status")
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun status(): HttpResponse<HealthCheckResponseDto> = HttpResponse.ok(HealthCheckResponseDto())

    @Get(HEALTH_CHECK_PATH)
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun health(): HttpResponse<HealthCheckResponseDto> =
        try {
            invitationsRepository.ping()
            HttpResponse.ok(HealthCheckResponseDto())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.error(e) { "Database health check failed" }
            HttpResponse.status<HealthCheckResponseDto>(HttpStatus.SERVICE_UNAVAILABLE)
                .body(HealthCheckResponseDto(status = "DOWN", message = "Database is unavailable"))
        }
}
