package io.smileinspector.ams.repository

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Property
import io.smileinspector.ams.entity.ACCOUNT_UID_IDX
import io.smileinspector.ams.entity.AccountKeyConfig
import jakarta.inject.Singleton
import kotlinx.coroutines.future.await
import kotlinx.coroutines.reactive.awaitFirstOrNull
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbAsyncTable
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedAsyncClient
import software.amazon.awssdk.enhanced.dynamodb.Key
import software.amazon.awssdk.enhanced.dynamodb.TableSchema
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional
import java.util.UUID

private val logger = KotlinLogging.logger {}

@Singleton
class AccountKeyConfigRepository(
    dynamoDbClient: DynamoDbEnhancedAsyncClient,
    @Property(name = "dynamodb.account-keys-config-table-name") private val tableName: String,
) {

    private val table: DynamoDbAsyncTable<AccountKeyConfig> = dynamoDbClient
        .table(tableName, TableSchema.fromBean(AccountKeyConfig::class.java))

    suspend fun save(accountKeyConfig: AccountKeyConfig): AccountKeyConfig {
        logger.info { "Saving account key config: ${accountKeyConfig.accountKey}" }
        table.putItem(accountKeyConfig).await()
        logger.info { "Account key config saved: ${accountKeyConfig.accountKey}" }
        return accountKeyConfig
    }

    suspend fun findByAccountKey(accountKey: String): AccountKeyConfig? {
        logger.debug { "Finding account key config by accountKey: $accountKey" }

        val key = Key.builder()
            .partitionValue(accountKey)
            .build()

        return table.getItem(key).await()
    }

    suspend fun findByAccountUid(accountUid: UUID): AccountKeyConfig? {
        logger.debug { "Finding account key configs by accountUid: $accountUid" }

        val index = table.index(ACCOUNT_UID_IDX)

        val queryConditional = QueryConditional.keyEqualTo(
            Key.builder()
                .partitionValue(accountUid.toString())
                .build()
        )

        val page = index.query(queryConditional).awaitFirstOrNull()
        return page?.items()?.firstOrNull()
    }

    suspend fun delete(accountKey: String) {
        logger.info { "Deleting account key config: $accountKey" }

        val key = Key.builder()
            .partitionValue(accountKey)
            .build()

        table.deleteItem(key).await()
        logger.info { "Account key config deleted: $accountKey" }
    }

    suspend fun exists(accountKey: String): Boolean {
        return findByAccountKey(accountKey) != null
    }

    suspend fun existsForAccount(accountUid: UUID): Boolean {
        return findByAccountUid(accountUid) != null
    }
}
