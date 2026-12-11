package io.smileinspector.ams.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.mockk.coEvery
import io.mockk.mockk
import io.smileinspector.ams.dto.SendEmailDto
import io.smileinspector.ams.service.EmailService
import jakarta.inject.Singleton

@Factory
class MockEmailServiceFactory {

    @Replaces(EmailService::class)
    @Singleton
    fun mockEmailService(): EmailService {
        return mockk<EmailService>(relaxed = true) {
            coEvery { sendEmail(any<SendEmailDto>()) } returns Unit
        }
    }
}
