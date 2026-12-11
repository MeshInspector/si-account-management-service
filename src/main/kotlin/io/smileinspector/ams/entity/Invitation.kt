package io.smileinspector.ams.entity

import io.micronaut.serde.annotation.Serdeable
import io.smileinspector.ams.util.toSeconds
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondaryPartitionKey
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondarySortKey
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSortKey
import java.time.Instant
import java.util.UUID

const val ACCOUNT_UID_CREATED_AT_IDX = "accountUid-createdAt-index"
const val ACCOUNT_UID_STATUS_IDX = "accountUid-status-index"
const val STATUS_EXPIRES_AT_IDX = "status-expiresAt-index"
const val EMAIL_STATUS_IDX = "email-status-index"
const val INVITED_BY_UID_CREATED_AT_IDX = "invitedByUid-createdAt-index"
const val UID_IDX = "uid-index"

enum class InvitationStatus(val value: String) {
    PENDING("PENDING"),
    ACCEPTED("ACCEPTED"),
    EXPIRED("EXPIRED"),
    CANCELLED("CANCELLED")
}

@Serdeable
@DynamoDbBean
data class Invitation(
    @get:DynamoDbPartitionKey
    @get:DynamoDbAttribute("uid")
    @get:DynamoDbSecondaryPartitionKey(indexNames = [
        UID_IDX
    ])
    var uid: String = "",

    @get:DynamoDbSortKey
    @get:DynamoDbAttribute("accountUid")
    @get:DynamoDbSecondaryPartitionKey(indexNames = [
        ACCOUNT_UID_CREATED_AT_IDX,
        ACCOUNT_UID_STATUS_IDX
    ])
    var accountUid: String = "",

    @get:DynamoDbAttribute("email")
    @get:DynamoDbSecondaryPartitionKey(indexNames = [
        EMAIL_STATUS_IDX
    ])
    var email: String = "",

    @get:DynamoDbAttribute("status")
    @get:DynamoDbSecondaryPartitionKey(indexNames = [
        STATUS_EXPIRES_AT_IDX
    ])
    @get:DynamoDbSecondarySortKey(indexNames = [
        EMAIL_STATUS_IDX,
        ACCOUNT_UID_STATUS_IDX
    ])
    var status: InvitationStatus = InvitationStatus.PENDING,

    @get:DynamoDbAttribute("createdAt")
    @get:DynamoDbSecondarySortKey(indexNames = [
        ACCOUNT_UID_CREATED_AT_IDX,
        INVITED_BY_UID_CREATED_AT_IDX
    ])
    var createdAt: String = "",

    @get:DynamoDbAttribute("expiresAt")
    @get:DynamoDbSecondarySortKey(indexNames = [
        STATUS_EXPIRES_AT_IDX
    ])
    var expiresAt: String = "",

    @get:DynamoDbAttribute("acceptedAt")
    var acceptedAt: String? = null,

    @get:DynamoDbAttribute("invitedByUid")
    @get:DynamoDbSecondaryPartitionKey(indexNames = [
        INVITED_BY_UID_CREATED_AT_IDX
    ])
    var invitedByUid: String = "",

    @get:DynamoDbAttribute("accountName")
    var accountName: String? = null,

    @get:DynamoDbAttribute("roleUids")
    var roleUids: List<String> = emptyList(),

    @get:DynamoDbAttribute("redirectTo")
    var redirectTo: String? = null,
) {
    companion object {
        fun create(
            accountUid: String,
            email: String,
            invitedByUid: String,
            expiresInDays: Int = 7,
            accountName: String? = null,
            roleUids: List<String> = emptyList(),
            redirectTo: String? = null
        ): Invitation {
            val now = Instant.now()
            val expiresAt = now.plusSeconds(expiresInDays.toSeconds())

            return Invitation(
                uid = UUID.randomUUID().toString(),
                accountUid = accountUid,
                email = email,
                status = InvitationStatus.PENDING,
                createdAt = now.toString(),
                expiresAt = expiresAt.toString(),
                invitedByUid = invitedByUid,
                accountName = accountName,
                roleUids = roleUids,
                redirectTo = redirectTo
            )
        }
    }
}
