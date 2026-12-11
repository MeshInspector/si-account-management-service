package io.smileinspector.ams.entity

import io.micronaut.serde.annotation.Serdeable
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSecondaryPartitionKey
import java.util.UUID

const val ACCOUNT_UID_IDX = "accountUid-index"

@Serdeable
@DynamoDbBean
data class AccountKeyConfig(
    @get:DynamoDbPartitionKey
    @get:DynamoDbAttribute("accountKey")
    var accountKey: String = "",

    @get:DynamoDbAttribute("accountUid")
    @get:DynamoDbSecondaryPartitionKey(indexNames = [ACCOUNT_UID_IDX])
    var accountUid: String = "",
) {
    companion object {
        fun create(
            accountKey: String,
            accountUid: UUID,
        ): AccountKeyConfig {
            return AccountKeyConfig(
                accountKey = accountKey,
                accountUid = accountUid.toString(),
            )
        }
    }
}
