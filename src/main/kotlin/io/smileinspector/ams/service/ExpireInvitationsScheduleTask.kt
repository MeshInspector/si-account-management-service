package io.smileinspector.ams.service

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.scheduling.TaskExecutors
import io.micronaut.scheduling.annotation.ExecuteOn
import io.micronaut.scheduling.annotation.Scheduled
import io.smileinspector.ams.entity.InvitationStatus
import io.smileinspector.ams.repository.InvitationsRepository
import jakarta.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.reactive.asFlow

private val logger = KotlinLogging.logger {}

@Singleton
class ExpireInvitationsScheduleTask(
    private val invitationsRepository: InvitationsRepository,
    private val appScope: CoroutineScope,
) {

    @ExecuteOn(TaskExecutors.SCHEDULED)
    @Scheduled(fixedDelay = "1h", initialDelay = "5s")
    fun expireInvitations() {
        logger.info { "Starting expiring invitations job" }

        appScope.launch {
            invitationsRepository.findExpiredInvitations()
                .map { it.items() }
                .asFlow()
                .collect { invitations ->
                    invitations.forEach {
                        it.status = InvitationStatus.EXPIRED
                    }
                    invitationsRepository.saveAll(invitations)
                }
        }

        logger.info { "Finished expiring invitations job" }
    }
}
