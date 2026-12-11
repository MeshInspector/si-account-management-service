package io.smileinspector.ams.entity

import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey

@DynamoDbBean
data class AccountRegion(
    @get:DynamoDbPartitionKey
    @get:DynamoDbAttribute("accountUid")
    var accountUid: String = "",

    @get:DynamoDbAttribute("defaultRegion")
    var defaultRegion: String? = null,

    @get:DynamoDbAttribute("hiddenRegions")
    var hiddenRegions: Set<String>? = null,

    @get:DynamoDbAttribute("enabledRegions")
    var enabledRegions: Set<String>? = null,

    @get:DynamoDbAttribute("mirroredRegions")
    var mirroredRegions: Map<String, String>? = null,
)
