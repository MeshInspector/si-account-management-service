package io.smileinspector.ams.repository

import io.smileinspector.ams.entity.Invitation
import jakarta.inject.Singleton
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Property
import io.smileinspector.ams.entity.ACCOUNT_UID_CREATED_AT_IDX
import io.smileinspector.ams.entity.ACCOUNT_UID_STATUS_IDX
import io.smileinspector.ams.entity.EMAIL_STATUS_IDX
import io.smileinspector.ams.entity.InvitationStatus
import io.smileinspector.ams.entity.STATUS_EXPIRES_AT_IDX
import io.smileinspector.ams.entity.UID_IDX
import io.smileinspector.ams.util.normalizeEmail
import io.smileinspector.ams.util.toExclusiveStartKey
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbAsyncTable
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedAsyncClient
import software.amazon.awssdk.enhanced.dynamodb.Key
import software.amazon.awssdk.enhanced.dynamodb.TableSchema
import software.amazon.awssdk.enhanced.dynamodb.model.Page
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional
import software.amazon.awssdk.enhanced.dynamodb.model.QueryEnhancedRequest
import kotlinx.coroutines.future.await
import kotlinx.coroutines.reactive.awaitFirst
import kotlinx.coroutines.reactive.awaitFirstOrNull
import software.amazon.awssdk.core.async.SdkPublisher
import software.amazon.awssdk.enhanced.dynamodb.model.WriteBatch
import java.time.Instant

private val logger = KotlinLogging.logger {}

private const val HEALTH_CHECK_KEY = "health-check"

@Singleton
class InvitationsRepository(
    private val ddbEnhancedAsyncClient: DynamoDbEnhancedAsyncClient,
    @Property(name = "dynamodb.invitations-table-name", defaultValue = "invitations") private val tableName: String
) {

    private val table: DynamoDbAsyncTable<Invitation> = ddbEnhancedAsyncClient
        .table(tableName, TableSchema.fromBean(Invitation::class.java))

    suspend fun ping() {
        table.getItem(Key.builder().partitionValue(HEALTH_CHECK_KEY).sortValue(HEALTH_CHECK_KEY).build()).await()
    }

    suspend fun save(invitation: Invitation): Invitation {
        logger.debug { "Saving invite: ${invitation.uid}" }
        table.putItem(invitation).await()
        return invitation
    }

    suspend fun saveAll(invitations: List<Invitation>) {
        logger.info { "Saving invitations list (${invitations.size})" }

        try {
            val chunkedInvitations = invitations.chunked(25)
            chunkedInvitations.forEach { chunk ->
                val writeBatches = chunk.map { invite ->
                    WriteBatch.builder(Invitation::class.java)
                        .mappedTableResource(table)
                        .addPutItem { builder -> builder.item(invite).build() }
                        .build()
                }

                ddbEnhancedAsyncClient.batchWriteItem { builder -> builder.writeBatches(writeBatches).build() }.await()
            }
            logger.info { "Successfully saved invitations (${invitations.size})" }
        } catch (e: Exception) {
            logger.error(e) { "Failed to save invitations: ${e.message}" }
        }
    }

    suspend fun findByUidAndAccountUid(uid: String, accountUid: String): Invitation? {
        logger.debug { "Finding invite by uid: $uid and accountUid: $accountUid" }

        val key = Key.builder()
            .partitionValue(uid)
            .sortValue(accountUid)
            .build()

        return table.getItem(key).await()
    }

    suspend fun findOneByUid(uid: String): Invitation? {
        logger.debug { "Finding invite by uid: $uid" }

        val index = table.index(UID_IDX)

        val queryConditional = QueryConditional.keyEqualTo(
            Key.builder()
                .partitionValue(uid)
                .build()
        )

        val page = index.query(queryConditional).awaitFirstOrNull() ?: return null
        return page.items().firstOrNull()
    }

    suspend fun findByAccountUid(accountUid: String, limit: Int, cursor: String?): Page<Invitation> {
        logger.debug { "Finding invitations by accountUid: $accountUid with cursor: $cursor, limit: $limit" }

        val index = table.index(ACCOUNT_UID_CREATED_AT_IDX)

        val queryConditional = QueryConditional.keyEqualTo(
            Key.builder()
                .partitionValue(accountUid)
                .build()
        )

        val queryRequestBuilder = QueryEnhancedRequest.builder()
            .queryConditional(queryConditional)
            .scanIndexForward(false) // Sort by createdAt descending (newest first)
            .limit(limit)

        val exclusiveStartKey = cursor?.toExclusiveStartKey()
        if (exclusiveStartKey != null) {
            queryRequestBuilder.exclusiveStartKey(exclusiveStartKey)
        }

        return index.query(queryRequestBuilder.build()).awaitFirst()
    }

    suspend fun findOneByEmailAndStatus(
        email: String,
        accountUid: String,
        status: InvitationStatus? = null
    ): Invitation? {
        logger.debug { "Finding invite by email: $email, status: $status and accountUid: $accountUid" }

        val index = table.index(EMAIL_STATUS_IDX)
        var key = Key.builder()
            .partitionValue(email.normalizeEmail())

        if (status != null) {
            key = key.sortValue(status.toString())
        }

        val queryConditional = QueryConditional.keyEqualTo(key.build())

        val queryRequestBuilder = QueryEnhancedRequest.builder()
            .queryConditional(queryConditional)

        val page = index.query(queryRequestBuilder.build()).awaitFirst()

        return page.items()
            .filter { it.accountUid == accountUid }
            .maxByOrNull { it.createdAt }
    }

    suspend fun findByEmailAndStatus(email: String, status: String?, limit: Int, cursor: String?): Page<Invitation> {
        logger.debug { "Finding invitations by email: $email, status: $status with cursor: $cursor, limit: $limit" }

        val index = table.index(EMAIL_STATUS_IDX)

        val keyBuilder = Key.builder()
            .partitionValue(email.normalizeEmail())

        if (status != null) {
            keyBuilder.sortValue(status)
        }

        val queryConditional = QueryConditional.keyEqualTo(keyBuilder.build())

        val queryRequestBuilder = QueryEnhancedRequest.builder()
            .queryConditional(queryConditional)
            .scanIndexForward(false) // Sort by status descending (newest first)
            .limit(limit)

        val exclusiveStartKey = cursor?.toExclusiveStartKey()
        if (exclusiveStartKey != null) {
            queryRequestBuilder.exclusiveStartKey(exclusiveStartKey)
        }

        return index.query(queryRequestBuilder.build()).awaitFirst()
    }

    suspend fun findByAccountUidAndStatus(accountUid: String, status: String, limit: Int, cursor: String?): Page<Invitation> {
        logger.debug { "Finding invitations by accountUid: $accountUid, status: $status with cursor: $cursor, limit: $limit" }

        val index = table.index(ACCOUNT_UID_STATUS_IDX)

        val queryConditional = QueryConditional.keyEqualTo(
            Key.builder()
                .partitionValue(accountUid)
                .sortValue(status)
                .build()
        )

        val queryRequestBuilder = QueryEnhancedRequest.builder()
            .queryConditional(queryConditional)
            .scanIndexForward(false) // Sort by createdAt descending (newest first)
            .limit(limit)

        // Add exclusive start key if cursor is provided
        val exclusiveStartKey = cursor?.toExclusiveStartKey()
        if (exclusiveStartKey != null) {
            queryRequestBuilder.exclusiveStartKey(exclusiveStartKey)
        }

        return index.query(queryRequestBuilder.build()).awaitFirst()
    }

    fun findExpiredInvitations(): SdkPublisher<Page<Invitation>> {
        logger.debug { "Finding expired invitations" }

        val index = table.index(STATUS_EXPIRES_AT_IDX)
        val now = Instant.now().toString()

        val keyForRange = Key.builder()
            .partitionValue(InvitationStatus.PENDING.value)
            .sortValue(now)
            .build()

        val queryRequest = QueryEnhancedRequest.builder()
            .queryConditional(QueryConditional.sortLessThanOrEqualTo(keyForRange))
            .build()

        return index.query(queryRequest)
    }

    suspend fun delete(uid: String, accountUid: String) {
        val key = Key.builder()
            .partitionValue(uid)
            .sortValue(accountUid)
            .build()

        table.deleteItem(key).await()
    }
}
