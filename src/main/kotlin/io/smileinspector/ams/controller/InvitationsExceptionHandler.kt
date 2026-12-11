package io.smileinspector.ams.controller

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpResponse
import io.micronaut.http.HttpStatus
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Error
import io.smileinspector.ams.dto.ErrorResponseDto
import io.smileinspector.ams.exception.InvitationAlreadyProcessedException
import io.smileinspector.ams.exception.InvitationExpiredException
import io.smileinspector.ams.exception.InvitationNotFoundException
import io.smileinspector.ams.exception.UserByEmailAlreadyExistException

private val logger = KotlinLogging.logger {}

@Controller
open class InvitationsExceptionHandler {

    @Error(exception = InvitationNotFoundException::class, global = true)
    fun handleInvitationNotFoundException(
        request: HttpRequest<*>,
        exception: InvitationNotFoundException
    ): HttpResponse<ErrorResponseDto> {
        logger.warn { "Invitation not found: ${exception.message}" }
        return HttpResponse.notFound(
            ErrorResponseDto(
                status = HttpStatus.NOT_FOUND.code,
                error = HttpStatus.NOT_FOUND.reason,
                message = exception.message ?: "Invitation not found",
                path = request.path,
            )
        )
    }

    @Error(exception = InvitationExpiredException::class, global = true)
    fun handleInvitationExpiredException(
        request: HttpRequest<*>,
        exception: InvitationExpiredException
    ): HttpResponse<ErrorResponseDto> {
        logger.warn { "Invitation expired: ${exception.message}" }
        return HttpResponse.badRequest(
            ErrorResponseDto(
                status = HttpStatus.BAD_REQUEST.code,
                error = HttpStatus.BAD_REQUEST.reason,
                message = exception.message ?: "Invitation expired",
                path = request.path,
            )
        )
    }

    @Error(exception = InvitationAlreadyProcessedException::class, global = true)
    fun handleInvitationProcessedException(
        request: HttpRequest<*>,
        exception: InvitationAlreadyProcessedException
    ): HttpResponse<ErrorResponseDto> {
        logger.warn { "Invitation processed: ${exception.message}" }
        return HttpResponse.badRequest(
            ErrorResponseDto(
                status = HttpStatus.BAD_REQUEST.code,
                error = HttpStatus.BAD_REQUEST.reason,
                message = exception.message ?: "Invitation processed",
                path = request.path,
            )
        )
    }

    @Error(exception = UserByEmailAlreadyExistException::class, global = true)
    fun handleUserByEmailAlreadyExistException(
        request: HttpRequest<*>,
        exception: UserByEmailAlreadyExistException
    ): HttpResponse<ErrorResponseDto> {
        logger.warn { "Invited user already exists: ${exception.message}" }
        return HttpResponse.status<ErrorResponseDto>(HttpStatus.CONFLICT).body(
            ErrorResponseDto(
                status = HttpStatus.CONFLICT.code,
                error = HttpStatus.CONFLICT.reason,
                message = exception.message ?: "Invited user already exists",
                path = request.path,
            )
        )
    }
}
