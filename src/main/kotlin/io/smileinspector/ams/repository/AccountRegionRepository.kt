package io.smileinspector.ams.repository

import io.micronaut.context.annotation.Property
import io.smileinspector.ams.entity.AccountRegion
import io.smileinspector.ams.entity.RegionSettings
import jakarta.inject.Singleton
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.future.await
import kotlinx.coroutines.reactive.asFlow
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedAsyncClient
import software.amazon.awssdk.enhanced.dynamodb.Key
import software.amazon.awssdk.enhanced.dynamodb.TableSchema
import java.util.UUID

@Singleton
class AccountRegionRepository(
    dynamoDbClient: DynamoDbEnhancedAsyncClient,
    @Property(name = "dynamodb.account-region-table-name") accountRegionTableName: String,
    @Property(name = "dynamodb.region-settings-table-name") regionSettingsTableName: String,
) {

    private val accountRegionTable = dynamoDbClient
        .table(accountRegionTableName, TableSchema.fromBean(AccountRegion::class.java))

    private val regionSettingsTable = dynamoDbClient
        .table(regionSettingsTableName, TableSchema.fromBean(RegionSettings::class.java))

    suspend fun findByAccountUid(accountUid: UUID): AccountRegion? {
        val key = Key.builder()
            .partitionValue(accountUid.toString())
            .build()

        return accountRegionTable.getItem(key).await()
    }

    suspend fun save(accountRegion: AccountRegion) {
        val item = accountRegion.copy(
            hiddenRegions = accountRegion.hiddenRegions?.ifEmpty { null },
            enabledRegions = accountRegion.enabledRegions?.ifEmpty { null },
        )
        accountRegionTable.putItem(item).await()
    }

    suspend fun findAllRegionSettings(): List<RegionSettings> {
        return regionSettingsTable.scan().items().asFlow().toList()
    }
}
