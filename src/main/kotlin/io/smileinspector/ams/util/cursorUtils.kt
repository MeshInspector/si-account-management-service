package io.smileinspector.ams.util

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.MapperFeature
import com.fasterxml.jackson.databind.json.JsonMapper
import io.github.oshai.kotlinlogging.KotlinLogging
import software.amazon.awssdk.services.dynamodb.model.AttributeValue
import java.util.Base64

private val logger = KotlinLogging.logger {}
private val jsonMapper: JsonMapper = JsonMapper.builder()
    .disable(MapperFeature.AUTO_DETECT_CREATORS)
    .build()

fun Map<String, AttributeValue>.toCursor(): String {
    val stringMap = mapValues { (_, v) -> v.s() }
    val json = jsonMapper.writeValueAsString(stringMap)
    return Base64.getEncoder().encodeToString(json.toByteArray())
}

fun String.toExclusiveStartKey(): Map<String, AttributeValue>? {
    if (this.isBlank()) return null

    return try {
        val decoded = Base64.getDecoder().decode(this)
        val json = String(decoded)

        val cursorData: Map<String, String> = jsonMapper.readValue(json, object : TypeReference<Map<String, String>>() {})

        val result = mutableMapOf<String, AttributeValue>()
        for ((key, value) in cursorData) {
            result[key] = AttributeValue.builder().s(value).build()
        }
        result
    } catch (e: Exception) {
        logger.error { "Error parsing string into exclusiveStartKey: ${e.message}" }
        null
    }
}
