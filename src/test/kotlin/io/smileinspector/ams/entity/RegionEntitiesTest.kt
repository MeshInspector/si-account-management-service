package io.smileinspector.ams.entity

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import software.amazon.awssdk.enhanced.dynamodb.TableSchema
import software.amazon.awssdk.services.dynamodb.model.AttributeValue

class RegionEntitiesTest : StringSpec({

    "RegionSettings should read isPublic and ignore storage attributes" {
        val schema = TableSchema.fromBean(RegionSettings::class.java)

        val item = schema.mapToItem(
            mapOf(
                "region" to AttributeValue.fromS("eu-central-1"),
                "name" to AttributeValue.fromS("EU"),
                "isPublic" to AttributeValue.fromBool(true),
                "bucket" to AttributeValue.fromS("bucket"),
                "secretKey" to AttributeValue.fromS("secret"),
            )
        )

        item shouldBe RegionSettings(region = "eu-central-1", name = "EU", isPublic = true)
        schema.mapToItem(mapOf("region" to AttributeValue.fromS("custom"))).isPublic shouldBe false
    }

    "AccountRegion should read hidden and enabled regions string sets" {
        val item = TableSchema.fromBean(AccountRegion::class.java).mapToItem(
            mapOf(
                "accountUid" to AttributeValue.fromS("uid"),
                "defaultRegion" to AttributeValue.fromS("us-east-1"),
                "hiddenRegions" to AttributeValue.fromSs(listOf("eu-central-1")),
                "enabledRegions" to AttributeValue.fromSs(listOf("us-east-1")),
            )
        )

        item shouldBe AccountRegion("uid", "us-east-1", setOf("eu-central-1"), setOf("us-east-1"))
    }

    "AccountRegion should round-trip mirrored regions as a map" {
        val schema = TableSchema.fromBean(AccountRegion::class.java)
        val mirrored = AttributeValue.fromM(mapOf("us-east-1" to AttributeValue.fromS("mirror.example")))

        val item = schema.mapToItem(mapOf("accountUid" to AttributeValue.fromS("uid"), "mirroredRegions" to mirrored))

        item.mirroredRegions shouldBe mapOf("us-east-1" to "mirror.example")
        schema.itemToMap(item, true)["mirroredRegions"] shouldBe mirrored
    }

    "AccountRegion should write hidden regions as string set and omit null ones" {
        val schema = TableSchema.fromBean(AccountRegion::class.java)

        schema.itemToMap(AccountRegion("uid", "us-east-1", setOf("eu-central-1")), true)["hiddenRegions"] shouldBe
            AttributeValue.fromSs(listOf("eu-central-1"))
        schema.itemToMap(AccountRegion("uid", "us-east-1", null), true).containsKey("hiddenRegions") shouldBe false
    }
})
