package io.smileinspector.ams.service

import io.smileinspector.ams.client.CloudApiClient
import io.smileinspector.ams.client.UsersApiClient
import io.smileinspector.ams.client.dto.MoveUserToAccountRequestDto
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.smileinspector.ams.dto.CreateInvitationRequestDto
import io.smileinspector.ams.dto.CursorPaginationRequestDto
import io.smileinspector.ams.dto.InvitationListResponseDto
import io.smileinspector.ams.dto.SendEmailDto
import io.smileinspector.ams.exception.InvitationAlreadyProcessedException
import io.smileinspector.ams.exception.InvitationExpiredException
import io.smileinspector.ams.exception.InvitationNotFoundException
import io.smileinspector.ams.entity.Invitation
import io.smileinspector.ams.repository.InvitationsRepository
import jakarta.inject.Singleton
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Property
import io.smileinspector.ams.auth.context.UserSecurityContext
import io.smileinspector.ams.client.dto.UserExistsRequestDto
import io.smileinspector.ams.util.normalizeEmail
import io.smileinspector.ams.util.orElse
import io.smileinspector.ams.entity.InvitationStatus
import java.time.Instant
import io.smileinspector.ams.dto.ErrorResponseDto
import io.smileinspector.ams.dto.InvitationResponseDto
import io.smileinspector.ams.util.toCursor
import io.smileinspector.ams.util.toHours
import io.smileinspector.ams.util.toSeconds
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID

private val logger = KotlinLogging.logger {}

@Singleton
class InvitationsService(
    private val invitationsRepository: InvitationsRepository,
    private val emailService: EmailService,
    @param:Property(name = "invitations.expires-in-days", defaultValue = "7") private val expiresInDays: Int,
    @param:Property(name = "invitations.base-url") private val baseUrl: String,
    @param:Property(name = "invitations.portal-url") private val portalUrl: String,
    @param:Property(name = "application.api-token") private val apiToken: String,
    private val accessControlService: AccessControlService,
    private val userSecurityContext: UserSecurityContext,
    private val cloudApiClient: CloudApiClient,
    private val usersApiClient: UsersApiClient,
) {

    private fun buildInvitationLink(
        accountUid: UUID,
        accountName: String,
        email: String,
        redirectTo: String?
    ): String {
        val encodedAccountUid = URLEncoder.encode(accountUid.toString(), StandardCharsets.UTF_8)
        val encodedAccountName = URLEncoder.encode(accountName, StandardCharsets.UTF_8)
        val encodedEmail = URLEncoder.encode(email, StandardCharsets.UTF_8)
        val baseLink = "$baseUrl?accountUid=$encodedAccountUid&accountName=$encodedAccountName&email=$encodedEmail"
        if (redirectTo.isNullOrBlank()) {
            return baseLink
        }
        val encodedRedirectTo = URLEncoder.encode(redirectTo, StandardCharsets.UTF_8)
        return "$baseLink&callback_url=$encodedRedirectTo"
    }

    suspend fun createInvitation(createRequest: CreateInvitationRequestDto): Pair<Invitation, Boolean> {
        val email = createRequest.email.normalizeEmail()
        val currentAccountUid = userSecurityContext.getAccountUid()
        val invitedToAccountUid = createRequest.accountUid?.let { UUID.fromString(createRequest.accountUid) } ?: currentAccountUid
        val subAccount = if (accessControlService.canManageAccount(invitedToAccountUid)) {
            null
        } else {
            accessControlService.findManageableSubAccount(invitedToAccountUid) ?: run {
                logger.warn { "User attempted to invite user $email into account $invitedToAccountUid" }
                throw IllegalAccessException("Insufficient permissions to invite user into $invitedToAccountUid")
            }
        }

        ensureAccountCanAddUser(invitedToAccountUid)

        val isRegisteredUser = cloudApiClient.existsByEmail(UserExistsRequestDto(email)).exists

        val accountName = when {
            subAccount != null -> subAccount.accountName
            invitedToAccountUid != currentAccountUid -> cloudApiClient.fetchAccount(invitedToAccountUid).accountName
            else -> userSecurityContext.getAccountName()
        }

        return sendInvitation(
            email = email,
            invitedToAccountUid = invitedToAccountUid,
            accountName = accountName,
            roleUids = createRequest.roleUids,
            redirectTo = createRequest.redirectTo,
            shouldResendPending = createRequest.shouldResend,
            isRegisteredUser = isRegisteredUser,
        )
    }

    private suspend fun ensureAccountCanAddUser(accountUid: UUID) {
        val usersLimit = try {
            cloudApiClient.fetchUsersLimit(accountUid)
        } catch (e: Exception) {
            logger.warn(e) { "Users limit of account $accountUid is unavailable, skipping the check" }
            return
        }
        val max = usersLimit.max ?: return
        if (usersLimit.current >= max) {
            logger.info { "Account $accountUid has ${usersLimit.current} of $max users, invitation refused" }
            throw IllegalArgumentException("The account has reached its limit of $max users")
        }
    }

    suspend fun sendInvitation(
        email: String,
        invitedToAccountUid: UUID,
        accountName: String,
        roleUids: List<String>?,
        redirectTo: String?,
        shouldResendPending: Boolean = false,
        isRegisteredUser: Boolean = false,
    ): Pair<Invitation, Boolean> {
        val invitedByUid = userSecurityContext.getCurrentUserUid().toString()
        logger.info { "Creating invitation for email: $email, accountUid: $invitedToAccountUid, accountName: $accountName" }

        var shouldResend = false
        val invitation = invitationsRepository.findOneByEmailAndStatus(
            email,
            invitedToAccountUid.toString()
        )?.let {
            if (it.status == InvitationStatus.PENDING && Instant.now().isBefore(Instant.parse(it.expiresAt))) {
                logger.info { "Invitation (uid: ${it.uid}) already sent" }
                shouldResend = shouldResendPending
            } else {
                // ACCEPTED, CANCELLED, EXPIRED or PENDING past expiresAt: there is no live invitation, so nobody gets spammed
                logger.info { "Invitation (uid: ${it.uid}) is not active (${it.status}), sending it again" }
                shouldResend = true
            }
            return@let it
        }.orElse {
            val newInvitationEntity = Invitation.create(
                accountUid = invitedToAccountUid.toString(),
                email = email,
                invitedByUid = invitedByUid,
                expiresInDays = expiresInDays,
                accountName = accountName,
                roleUids = roleUids ?: emptyList(),
                redirectTo = redirectTo
            )

            val newInvitation = invitationsRepository.save(newInvitationEntity)
            logger.info { "Invitation created (uid: ${newInvitation.uid})" }
            shouldResend = true

            return@orElse newInvitation
        }

        if (shouldResend) {
            invitation.accountName = accountName
            invitation.status = InvitationStatus.PENDING
            invitation.expiresAt = Instant.now().plusSeconds(expiresInDays.toSeconds()).toString()
            invitation.roleUids = roleUids ?: invitation.roleUids
            invitation.redirectTo = redirectTo ?: invitation.redirectTo
            invitationsRepository.save(invitation)

            val invitationLink = if (isRegisteredUser) {
                "${portalUrl.trimEnd('/')}/invitations/${invitation.uid}"
            } else {
                buildInvitationLink(
                    accountUid = invitedToAccountUid,
                    accountName = accountName,
                    email = email,
                    redirectTo = invitation.redirectTo
                )
            }

            val params = mapOf(
                "organizationName" to accountName,
                "invitationLink" to invitationLink,
                "linkTtlInHours" to expiresInDays.toHours().toString(),
            ) + if (isRegisteredUser) mapOf("registeredUser" to "true") else emptyMap()
            emailService.sendEmail(
                SendEmailDto(
                    to = email,
                    subject = "You've been invited to $accountName",
                    templateName = TemplateName.INVITATION,
                    templateParams = params
                )
            )
        } else {
            logger.info { "Skipped sending invitation to email: $email (UID: ${invitation.uid})" }
        }

        return invitation to shouldResend
    }

    suspend fun getInvitation(uid: String): Invitation {
        val invitation = invitationsRepository.findOneByUid(uid)
            ?: throw InvitationNotFoundException("Invitation with uid: $uid not found")

        val accountUid = UUID.fromString(invitation.accountUid)
        val isInvitee = invitation.email == userSecurityContext.getCurrentUserEmail().normalizeEmail()
        if (!isInvitee && !accessControlService.canManageInvitations(accountUid)) {
            logger.warn { "User (${userSecurityContext.getCurrentUserUid()}) attempted to get invitation in account: $accountUid" }
            throw IllegalAccessException("Insufficient permissions to get invitation in account $accountUid")
        }

        logger.info { "Retrieving invitation: $uid for accountUid: $accountUid" }

        return invitation
    }

    suspend fun listInvitationsAsCurrentUser(
        inputAccountUid: UUID? = null,
        paginationRequest: CursorPaginationRequestDto,
        status: String? = null,
        email: String? = null
    ): InvitationListResponseDto {
        val accountUid = inputAccountUid ?: userSecurityContext.getAccountUid()
        if (!accessControlService.canManageInvitations(accountUid)) {
            logger.warn { "User (${userSecurityContext.getCurrentUserUid()}) attempted to list invitations in account: $accountUid" }
            throw IllegalAccessException("Insufficient permissions to list invitations in account $accountUid")
        }

        return listInvitations(accountUid, paginationRequest, status, email)
    }

    suspend fun listInvitations(
        accountUid: UUID? = null,
        paginationRequest: CursorPaginationRequestDto,
        status: String? = null,
        email: String? = null,
    ): InvitationListResponseDto {
        logger.info { "Getting invitations for accountUid: $accountUid with cursor: ${paginationRequest.cursor}, limit: ${paginationRequest.limit}, status: $status, email: $email" }

        val result = when {
            email != null -> {
                invitationsRepository.findByEmailAndStatus(
                    email,
                    status,
                    paginationRequest.limit,
                    paginationRequest.cursor
                )
            }
            status != null -> {
                invitationsRepository.findByAccountUidAndStatus(
                    accountUid.toString(),
                    status,
                    paginationRequest.limit,
                    paginationRequest.cursor
                )
            }
            else -> {
                invitationsRepository.findByAccountUid(accountUid.toString(), paginationRequest.limit, paginationRequest.cursor)
            }
        }

        val allItems = result.items()
        val items = if (email != null) {
            // Just to be sure we are responding invitations by certain account
            allItems.filter { it.accountUid == accountUid.toString() }.take(paginationRequest.limit)
        } else {
            allItems
        }

        val nextCursor = result.lastEvaluatedKey()?.toCursor()
        val hasMore = result.lastEvaluatedKey() != null

        return InvitationListResponseDto(
            items = items.map { InvitationResponseDto.from(it) },
            nextCursor = nextCursor,
            hasMore = hasMore
        )
    }

    suspend fun cancelInvitation(uid: String): Invitation {
        val invitation = invitationsRepository.findOneByUid(uid)
            ?: throw InvitationNotFoundException("Invitation with uid = $uid not found")

        val accountUid = UUID.fromString(invitation.accountUid)
        if (!accessControlService.canManageInvitations(accountUid)) {
            logger.warn { "User (${userSecurityContext.getCurrentUserUid()}) attempted to cancel invitation in account: $accountUid" }
            throw IllegalAccessException("Insufficient permissions to cancel invitation in account $accountUid")
        }

        logger.info { "Cancelling invitation: $uid for accountUid: $accountUid" }

        if (invitation.status != InvitationStatus.PENDING) {
            throw InvitationAlreadyProcessedException("Cannot cancel invitation with status: ${invitation.status}")
        }

        invitation.status = InvitationStatus.CANCELLED
        val updatedInvitation = invitationsRepository.save(invitation)
        logger.info { "Invitation (uid: $uid) cancelled" }

        return updatedInvitation
    }

    suspend fun acceptInvitation(uid: String): Invitation {
        logger.info { "Accepting invitation: $uid" }

        val invitation = invitationsRepository.findOneByUid(uid)
            ?: throw InvitationNotFoundException("Invitation with uid: $uid not found")

        ensurePending(invitation)
        val now = Instant.now()

        // Disabled in prior to registration via lambda triggers
        // val createCognitoUserDto = CreateCognitoConfirmedUserDto(
        //     accountUid = invitation.accountUid,
        //     email = invitation.email,
        //     password = acceptRequest.password
        // )
        // cognitoUserService.createConfirmedUser(createCognitoUserDto)

        invitation.status = InvitationStatus.ACCEPTED
        invitation.acceptedAt = now.toString()

        val updatedInvitation = invitationsRepository.save(invitation)
        logger.info { "Invitation (uid: $uid) accepted" }

        return updatedInvitation
    }

    suspend fun joinInvitation(uid: String): Invitation {
        val invitation = invitationsRepository.findOneByUid(uid)
            ?: throw InvitationNotFoundException("Invitation with uid: $uid not found")

        val userUid = userSecurityContext.getCurrentUserUid()
        if (invitation.email != userSecurityContext.getCurrentUserEmail().normalizeEmail()) {
            logger.warn { "User ($userUid) attempted to join with invitation $uid sent to another email" }
            throw IllegalAccessException("This invitation was sent to another email")
        }
        ensurePending(invitation)

        logger.info { "User ($userUid) joins account ${invitation.accountUid} with invitation $uid" }
        try {
            usersApiClient.moveUserToAccount(
                userUid,
                MoveUserToAccountRequestDto(invitation.accountUid, invitation.roleUids),
                "Bearer $apiToken",
            )
        } catch (e: HttpClientResponseException) {
            if (e.status != HttpStatus.BAD_REQUEST && e.status != HttpStatus.CONFLICT) throw e
            val message = e.response.getBody(ErrorResponseDto::class.java).map { it.message }.orElse(e.message)
            throw IllegalArgumentException(message)
        }

        invitation.status = InvitationStatus.ACCEPTED
        invitation.acceptedAt = Instant.now().toString()
        val updatedInvitation = invitationsRepository.save(invitation)
        logger.info { "Invitation (uid: $uid) accepted by registered user $userUid" }

        return updatedInvitation
    }

    private suspend fun ensurePending(invitation: Invitation) {
        if (invitation.status != InvitationStatus.PENDING) {
            throw InvitationAlreadyProcessedException("Cannot accept invitation with status: ${invitation.status}")
        }
        if (Instant.now().isAfter(Instant.parse(invitation.expiresAt))) {
            invitation.status = InvitationStatus.EXPIRED
            invitationsRepository.save(invitation)
            throw InvitationExpiredException("Invitation has expired")
        }
    }

    suspend fun deleteInvitation(uid: String) {
        val invitation = invitationsRepository.findOneByUid(uid)
            ?: throw InvitationNotFoundException("Invitation with uid = $uid not found")

        val accountUid = UUID.fromString(invitation.accountUid)
        if (!accessControlService.canManageInvitations(accountUid)) {
            logger.warn { "User (${userSecurityContext.getCurrentUserUid()}) attempted to delete invitation in account: $accountUid" }
            throw IllegalAccessException("Insufficient permissions to delete invitation in account $accountUid")
        }

        logger.info { "Deleting invitation: $uid for accountUid: $accountUid" }

        invitationsRepository.delete(uid, invitation.accountUid)
        logger.info { "Invitation (uid: $uid) deleted" }
    }
}
