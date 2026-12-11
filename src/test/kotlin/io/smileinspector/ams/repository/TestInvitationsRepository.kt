package io.smileinspector.ams.repository

import io.micronaut.context.annotation.Value
import io.smileinspector.ams.entity.ACCOUNT_UID_CREATED_AT_IDX
import io.smileinspector.ams.entity.ACCOUNT_UID_STATUS_IDX
import io.smileinspector.ams.entity.EMAIL_STATUS_IDX
import io.smileinspector.ams.entity.INVITED_BY_UID_CREATED_AT_IDX
import io.smileinspector.ams.entity.STATUS_EXPIRES_AT_IDX
import io.smileinspector.ams.entity.UID_IDX
import jakarta.inject.Singleton
import kotlinx.coroutines.future.await
import software.amazon.awssdk.services.dynamodb.DynamoDbAsyncClient
import software.amazon.awssdk.services.dynamodb.model.AttributeDefinition
import software.amazon.awssdk.services.dynamodb.model.BillingMode
import software.amazon.awssdk.services.dynamodb.model.CreateTableRequest
import software.amazon.awssdk.services.dynamodb.model.GlobalSecondaryIndex
import software.amazon.awssdk.services.dynamodb.model.KeySchemaElement
import software.amazon.awssdk.services.dynamodb.model.KeyType
import software.amazon.awssdk.services.dynamodb.model.Projection
import software.amazon.awssdk.services.dynamodb.model.ProjectionType
import software.amazon.awssdk.services.dynamodb.model.ResourceNotFoundException
import software.amazon.awssdk.services.dynamodb.model.ScalarAttributeType
import software.amazon.awssdk.services.dynamodb.model.TableStatus

@Singleton
open class TestInvitationsRepository(
    private val dynamoDbClient: DynamoDbAsyncClient,
    @Value("\${dynamodb.invitations-table-name:invitations}") private val tableName: String
) {

    open suspend fun createTables() {
        try {
            val existingTable = dynamoDbClient.describeTable { it.tableName(tableName) }.await()
            if (existingTable.table().tableStatus() == TableStatus.ACTIVE) {
                return
            }
        } catch (e: ResourceNotFoundException) {
            // Table doesn't exist, proceed with creation
        }

        val attributeDefinitions = listOf(
            AttributeDefinition.builder()
                .attributeName("uid")
                .attributeType(ScalarAttributeType.S)
                .build(),
            AttributeDefinition.builder()
                .attributeName("accountUid")
                .attributeType(ScalarAttributeType.S)
                .build(),
            AttributeDefinition.builder()
                .attributeName("email")
                .attributeType(ScalarAttributeType.S)
                .build(),
            AttributeDefinition.builder()
                .attributeName("status")
                .attributeType(ScalarAttributeType.S)
                .build(),
            AttributeDefinition.builder()
                .attributeName("createdAt")
                .attributeType(ScalarAttributeType.S)
                .build(),
            AttributeDefinition.builder()
                .attributeName("expiresAt")
                .attributeType(ScalarAttributeType.S)
                .build(),
            AttributeDefinition.builder()
                .attributeName("invitedByUid")
                .attributeType(ScalarAttributeType.S)
                .build()
        )

        val keySchema = listOf(
            KeySchemaElement.builder()
                .attributeName("uid")
                .keyType(KeyType.HASH)
                .build(),
            KeySchemaElement.builder()
                .attributeName("accountUid")
                .keyType(KeyType.RANGE)
                .build()
        )

        val globalSecondaryIndexes = listOf(
            // email-status-index
            GlobalSecondaryIndex.builder()
                .indexName(EMAIL_STATUS_IDX)
                .keySchema(
                    KeySchemaElement.builder()
                        .attributeName("email")
                        .keyType(KeyType.HASH)
                        .build(),
                    KeySchemaElement.builder()
                        .attributeName("status")
                        .keyType(KeyType.RANGE)
                        .build()
                )
                .projection(Projection.builder().projectionType(ProjectionType.ALL).build())
                .build(),
            // accountUid-createdAt-index
            GlobalSecondaryIndex.builder()
                .indexName(ACCOUNT_UID_CREATED_AT_IDX)
                .keySchema(
                    KeySchemaElement.builder()
                        .attributeName("accountUid")
                        .keyType(KeyType.HASH)
                        .build(),
                    KeySchemaElement.builder()
                        .attributeName("createdAt")
                        .keyType(KeyType.RANGE)
                        .build()
                )
                .projection(Projection.builder().projectionType(ProjectionType.ALL).build())
                .build(),
            // accountUid-status-index
            GlobalSecondaryIndex.builder()
                .indexName(ACCOUNT_UID_STATUS_IDX)
                .keySchema(
                    KeySchemaElement.builder()
                        .attributeName("accountUid")
                        .keyType(KeyType.HASH)
                        .build(),
                    KeySchemaElement.builder()
                        .attributeName("status")
                        .keyType(KeyType.RANGE)
                        .build()
                )
                .projection(Projection.builder().projectionType(ProjectionType.ALL).build())
                .build(),
            // status-expiresAt-index
            GlobalSecondaryIndex.builder()
                .indexName(STATUS_EXPIRES_AT_IDX)
                .keySchema(
                    KeySchemaElement.builder()
                        .attributeName("status")
                        .keyType(KeyType.HASH)
                        .build(),
                    KeySchemaElement.builder()
                        .attributeName("expiresAt")
                        .keyType(KeyType.RANGE)
                        .build()
                )
                .projection(Projection.builder().projectionType(ProjectionType.ALL).build())
                .build(),
            // invitedByUid-createdAt-index
            GlobalSecondaryIndex.builder()
                .indexName(INVITED_BY_UID_CREATED_AT_IDX)
                .keySchema(
                    KeySchemaElement.builder()
                        .attributeName("invitedByUid")
                        .keyType(KeyType.HASH)
                        .build(),
                    KeySchemaElement.builder()
                        .attributeName("createdAt")
                        .keyType(KeyType.RANGE)
                        .build()
                )
                .projection(Projection.builder().projectionType(ProjectionType.ALL).build())
                .build(),
            // uid-index
            GlobalSecondaryIndex.builder()
                .indexName(UID_IDX)
                .keySchema(
                    KeySchemaElement.builder()
                        .attributeName("uid")
                        .keyType(KeyType.HASH)
                        .build()
                )
                .projection(Projection.builder().projectionType(ProjectionType.ALL).build())
                .build()
        )

        val createTableRequest = CreateTableRequest.builder()
            .tableName(tableName)
            .keySchema(keySchema)
            .attributeDefinitions(attributeDefinitions)
            .globalSecondaryIndexes(globalSecondaryIndexes)
            .billingMode(BillingMode.PAY_PER_REQUEST)
            .build()

        dynamoDbClient.createTable(createTableRequest).await()
    }
}
