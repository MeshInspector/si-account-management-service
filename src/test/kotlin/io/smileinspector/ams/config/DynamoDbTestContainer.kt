package io.smileinspector.ams.config

import org.testcontainers.localstack.LocalStackContainer
import org.testcontainers.utility.DockerImageName
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class DynamoDbTestContainer {
    companion object {
        private val containerCounter = AtomicInteger(0)
        private val containers = ConcurrentHashMap<String, LocalStackContainer>()
    }

    private val containerId = containerCounter.incrementAndGet().toString()

    val instance: LocalStackContainer by lazy {
        containers.computeIfAbsent(containerId) {
            LocalStackContainer(DockerImageName.parse("localstack/localstack:3.8.1"))
                .withServices("dynamodb")
        }
    }

    fun start(): Map<String, String> {
        if (!instance.isRunning) {
            instance.start()
        }

        val endpoint = "http://${instance.host}:${instance.getMappedPort(4566)}"
        System.setProperty("dynamodb.endpoint", endpoint)
        System.setProperty("aws.region", instance.region)
        System.setProperty("aws.access-key", instance.accessKey)
        System.setProperty("aws.secret-key", instance.secretKey)

        return mapOf(
            "endpoint" to endpoint,
            "region" to instance.region,
            "accessKey" to instance.accessKey,
            "secretKey" to instance.secretKey
        )
    }
}
