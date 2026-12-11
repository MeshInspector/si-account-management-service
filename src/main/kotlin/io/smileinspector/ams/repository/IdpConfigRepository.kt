package io.smileinspector.ams.repository

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Property
import io.smileinspector.ams.entity.IdpConfig
import jakarta.inject.Singleton
import kotlinx.coroutines.future.await
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbAsyncTable
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedAsyncClient
import software.amazon.awssdk.enhanced.dynamodb.Key
import software.amazon.awssdk.enhanced.dynamodb.TableSchema
import java.util.UUID

private val logger = KotlinLogging.logger {}

@Singleton
class IdpConfigRepository(
    dynamoDbClient: DynamoDbEnhancedAsyncClient,
    @Property(name = "dynamodb.idp-config-table-name") private val tableName: String,
) {
    private val table: DynamoDbAsyncTable<IdpConfig> = dynamoDbClient
        .table(tableName, TableSchema.fromBean(IdpConfig::class.java))

    suspend fun save(idpConfig: IdpConfig): IdpConfig {
        logger.info { "Saving IdP config for account: ${idpConfig.accountUid}" }
        table.putItem(idpConfig).await()
        logger.info { "IdP config saved for account: ${idpConfig.accountUid}" }
        return idpConfig
    }

    suspend fun findByAccountUid(accountUid: UUID): IdpConfig? {
        logger.debug { "Finding IdP config by accountUid: $accountUid" }

        val key = Key.builder()
            .partitionValue(accountUid.toString())
            .build()

        return table.getItem(key).await()
    }

    suspend fun delete(accountUid: UUID) {
        logger.info { "Deleting IdP config for account: $accountUid" }

        val key = Key.builder()
            .partitionValue(accountUid.toString())
            .build()

        table.deleteItem(key).await()
        logger.info { "IdP config deleted for account: $accountUid" }
    }

    suspend fun exists(accountUid: UUID): Boolean {
        return findByAccountUid(accountUid) != null
    }
}
