package io.smileinspector.ams.controller

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpResponse
import io.micronaut.http.HttpStatus
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Error
import io.smileinspector.ams.dto.ErrorResponseDto
import io.smileinspector.ams.exception.ExternalIdpAlreadyExistsException

private val logger = KotlinLogging.logger {}

@Controller
open class ExternalIdpExceptionHandler {

    @Error(exception = ExternalIdpAlreadyExistsException::class, global = true)
    fun handleExternalIdpAlreadyExistsException(
        request: HttpRequest<*>,
        exception: ExternalIdpAlreadyExistsException
    ): HttpResponse<ErrorResponseDto> {
        logger.warn { "External IdP already exists: ${exception.message}" }
        return HttpResponse.status<ErrorResponseDto>(HttpStatus.CONFLICT).body(
            ErrorResponseDto(
                status = HttpStatus.CONFLICT.code,
                error = HttpStatus.CONFLICT.reason,
                message = exception.message ?: "External IdP already exists",
                path = request.path,
            )
        )
    }
}
