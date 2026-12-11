package io.smileinspector.ams.controller

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpResponse
import io.micronaut.http.HttpStatus
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Error
import io.micronaut.http.exceptions.HttpStatusException
import io.micronaut.security.authentication.AuthorizationException
import io.smileinspector.ams.dto.ErrorResponseDto
import io.smileinspector.ams.exception.ObjectNotFoundException
import jakarta.validation.ConstraintViolationException

private val logger = KotlinLogging.logger {}

@Controller
open class GlobalExceptionHandler {

    @Error(exception = IllegalAccessException::class, global = true)
    fun handleIllegalAccess(
        request: HttpRequest<*>,
        exception: IllegalAccessException
    ): HttpResponse<ErrorResponseDto> {
        logger.warn { "Illegal access: ${exception.message}" }
        return HttpResponse.status<ErrorResponseDto>(HttpStatus.FORBIDDEN).body(
            ErrorResponseDto(
                status = HttpStatus.FORBIDDEN.code,
                error = HttpStatus.FORBIDDEN.reason,
                message = exception.message ?: "You do not have permission to perform this action",
                path = request.path,
            )
        )
    }

    @Error(exception = IllegalArgumentException::class, global = true)
    fun handleIllegalArgumentException(
        request: HttpRequest<*>,
        exception: IllegalArgumentException
    ): HttpResponse<ErrorResponseDto> {
        logger.warn { "Illegal argument: ${exception.message}" }
        return HttpResponse.badRequest(
            ErrorResponseDto(
                status = HttpStatus.BAD_REQUEST.code,
                error = HttpStatus.BAD_REQUEST.reason,
                message = exception.message ?: "Invalid request parameters",
                path = request.path,
            )
        )
    }

    @Error(exception = ConstraintViolationException::class, global = true)
    fun handleConstraintViolationException(
        request: HttpRequest<*>,
        exception: ConstraintViolationException
    ): HttpResponse<ErrorResponseDto> {
        logger.warn { "Validation failed: ${exception.message}" }
        return HttpResponse.badRequest(
            ErrorResponseDto(
                status = HttpStatus.BAD_REQUEST.code,
                error = HttpStatus.BAD_REQUEST.reason,
                message = exception.constraintViolations.joinToString("; ") { it.message },
                path = request.path,
            )
        )
    }

    @Error(exception = ObjectNotFoundException::class, global = true)
    fun handleObjectNotFoundException(
        request: HttpRequest<*>,
        exception: ObjectNotFoundException
    ): HttpResponse<ErrorResponseDto> {
        logger.warn { "Object not found: ${exception.message}" }
        return HttpResponse.notFound(
            ErrorResponseDto(
                status = HttpStatus.NOT_FOUND.code,
                error = HttpStatus.NOT_FOUND.reason,
                message = exception.message ?: "Object not found",
                path = request.path
            )
        )
    }

    @Error(exception = HttpStatusException::class, global = true)
    fun handleHttpStatusException(
        request: HttpRequest<*>,
        exception: HttpStatusException
    ): HttpResponse<ErrorResponseDto> {
        logger.warn { "${exception.status.code} ${request.method} ${request.path}: ${exception.message}" }
        return HttpResponse.status<ErrorResponseDto>(exception.status).body(
            ErrorResponseDto(
                status = exception.status.code,
                error = exception.status.reason,
                message = exception.message ?: exception.status.reason,
                path = request.path
            )
        )
    }

    @Error(exception = RuntimeException::class, global = true)
    fun handleException(
        request: HttpRequest<*>,
        exception: Exception
    ): HttpResponse<ErrorResponseDto> {
        logger.error(exception) { "Unexpected error: ${exception.message}" }
        return HttpResponse.serverError(
            ErrorResponseDto(
                status = HttpStatus.INTERNAL_SERVER_ERROR.code,
                error = "Internal Server Error",
                message = "An unexpected error occurred",
                path = request.path
            )
        )
    }

    @Error(exception = AuthorizationException::class, global = true)
    fun handleAuthorizationException(request: HttpRequest<*>, exception: AuthorizationException): HttpResponse<ErrorResponseDto> {
        logger.error(exception) { "Authorization error: ${exception.message}" }
        return HttpResponse.status<ErrorResponseDto>(HttpStatus.UNAUTHORIZED).body(
            ErrorResponseDto(
                status = HttpStatus.UNAUTHORIZED.code,
                error = HttpStatus.UNAUTHORIZED.reason,
                message = exception.message ?: "Authorization error",
                path = request.path
            )
        )
    }
}
