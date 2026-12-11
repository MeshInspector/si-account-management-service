package io.smileinspector.ams.entity

import io.micronaut.serde.annotation.Serdeable
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey
import java.util.UUID

@Serdeable
@DynamoDbBean
data class IdpConfig(
    @get:DynamoDbPartitionKey
    @get:DynamoDbAttribute("accountUid")
    var accountUid: String = "",

    @get:DynamoDbAttribute("clientId")
    var clientId: String = "",

    @get:DynamoDbAttribute("redirectUri")
    var redirectUri: String = "",

    @get:DynamoDbAttribute("signOutUrl")
    var logoutUri: String = "",

    @get:DynamoDbAttribute("viewerUrl")
    var viewerUrl: String = "",

    @get:DynamoDbAttribute("identityProvider")
    var identityProvider: String = "",

    @get:DynamoDbAttribute("scope")
    var scope: String = "",

    @get:DynamoDbAttribute("provider")
    var provider: String = "",

    @get:DynamoDbAttribute("keycloakClientId")
    var keycloakClientId: String = "",
) {
    fun activeProvider(): ExternalIdpProvider = ExternalIdpProvider.parse(provider)

    companion object {
        fun create(
            accountUid: UUID,
            clientId: String,
            redirectUri: String,
            logoutUri: String,
            viewerUrl: String,
            identityProvider: String,
            scopes: List<String> = listOf("openid", "email", "profile"),
            provider: ExternalIdpProvider = ExternalIdpProvider.COGNITO,
            keycloakClientId: String = "",
        ): IdpConfig {
            return IdpConfig(
                accountUid = accountUid.toString(),
                clientId = clientId,
                redirectUri = redirectUri,
                logoutUri = logoutUri,
                viewerUrl = viewerUrl,
                identityProvider = identityProvider,
                scope = scopes.joinToString(" "),
                provider = provider.name,
                keycloakClientId = keycloakClientId,
            )
        }
    }
}
