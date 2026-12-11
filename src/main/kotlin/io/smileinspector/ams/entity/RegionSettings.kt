package io.smileinspector.ams.entity

import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey

@DynamoDbBean
data class RegionSettings(
    @get:DynamoDbPartitionKey
    @get:DynamoDbAttribute("region")
    var region: String = "",

    @get:DynamoDbAttribute("name")
    var name: String? = null,

    @get:DynamoDbAttribute("isPublic")
    var isPublic: Boolean = false,
)
