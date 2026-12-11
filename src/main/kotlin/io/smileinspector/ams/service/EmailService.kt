package io.smileinspector.ams.service

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Property
import io.micronaut.email.AsyncEmailSender
import io.micronaut.email.BodyType
import io.micronaut.email.Email
import io.micronaut.email.MultipartBody
import io.micronaut.email.template.TemplateBody
import io.micronaut.views.ModelAndView
import io.smileinspector.ams.dto.SendEmailDto
import jakarta.inject.Singleton
import jakarta.validation.Valid
import kotlinx.coroutines.reactive.awaitFirst

private val logger = KotlinLogging.logger {}

object TemplateName {
    const val INVITATION = "invitation-template"
}

@Singleton
open class EmailService(
    private val asyncEmailSender: AsyncEmailSender<Any, Any>,
    @Property(name = "invitations.email-from") private val emailFrom: String,
) {

    open suspend fun sendEmail(@Valid emailDto: SendEmailDto) {
        logger.info { "Sending email to ${emailDto.to} with subject: ${emailDto.subject}, templateName: ${emailDto.templateName}" }

        try {
            asyncEmailSender.sendAsync(
                Email.builder()
                    .from(emailFrom)
                    .to(emailDto.to)
                    .subject(emailDto.subject)
                    .body(
                        MultipartBody(
                            TemplateBody(BodyType.HTML, ModelAndView("${emailDto.templateName}-html", emailDto.templateParams)),
                            TemplateBody(BodyType.TEXT, ModelAndView("${emailDto.templateName}-text", emailDto.templateParams)),
                        )
                    )
            ).awaitFirst()
            logger.info { "Email successfully queued for sending to ${emailDto.to}" }
        } catch (e: Exception) {
            logger.error(e) { "Failed to send email to ${emailDto.to} with subject: ${emailDto.subject}, templateName: ${emailDto.templateName}" }
            throw e
        }
    }
}
