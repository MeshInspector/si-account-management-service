package io.smileinspector.ams.service

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.smileinspector.ams.config.KeycloakConfig
import java.util.UUID

private val BASE_URL: String? = System.getenv("KEYCLOAK_IT_BASE_URL")

class KeycloakExternalIdpServiceIT : StringSpec({

    "creates, describes and deletes an account idp and embed client in a real keycloak".config(enabled = BASE_URL != null) {
        val keycloak = KeycloakConfig().keycloakAdmin(BASE_URL!!, "main", "si-ams", System.getenv("KEYCLOAK_IT_AMS_SECRET") ?: "ams-s3cret")
        val realm = keycloak.realm("main")
        val service = KeycloakExternalIdpService(keycloak, BASE_URL, "main", "si-first-broker-login", "si-embed-browser", "smileinspector-login", "https://viewer.example.com")
        val accountUid = UUID.randomUUID()
        val alias = ExternalIdpService.createProviderName(accountUid)
        val clientId = KeycloakExternalIdpService.embedClientId(accountUid)

        service.createIdentityProvider(
            alias = alias,
            accountUid = accountUid,
            issuerUrl = "https://issuer.example.com",
            authorizeUrl = "https://issuer.example.com/auth",
            tokenUrl = "https://issuer.example.com/token",
            jwksUri = "https://issuer.example.com/certs",
            clientId = "tenant-client",
            clientSecret = "tenant-secret",
            userInfoUrl = null,
            scopes = listOf("openid", "email", "profile"),
        )
        service.createClient(clientId, alias, listOf("https://clinic.example.com/cb"), listOf("https://clinic.example.com/out"), null)

        val idp = service.describeIdentityProvider(alias)!!
        idp.issuerUrl shouldBe "https://issuer.example.com"
        idp.clientId shouldBe "tenant-client"
        idp.scopes shouldBe listOf("openid", "email", "profile")
        val idpRepresentation = realm.identityProviders().get(alias).toRepresentation()
        idpRepresentation.isHideOnLogin shouldBe true
        idpRepresentation.firstBrokerLoginFlowAlias shouldBe "si-first-broker-login"
        idpRepresentation.config[KeycloakExternalIdpService.ACCOUNT_UID_CONFIG] shouldBe accountUid.toString()

        val client = service.describeEmbedClient(clientId)!!
        client.callbackUrls shouldBe listOf("https://clinic.example.com/cb")
        client.logoutUrls shouldBe listOf("https://clinic.example.com/out")
        val clientRepresentation = realm.clients().findByClientId(clientId).first()
        clientRepresentation.attributes[KeycloakExternalIdpService.CLIENT_IDP_ATTRIBUTE] shouldBe alias
        clientRepresentation.webOrigins shouldContain "https://viewer.example.com"
        clientRepresentation.authenticationFlowBindingOverrides["browser"].isNullOrBlank() shouldBe false

        service.deleteEmbedClient(clientId)
        service.deleteIdentityProvider(alias)
        service.describeEmbedClient(clientId) shouldBe null
        service.describeIdentityProvider(alias) shouldBe null
        keycloak.close()
    }
})
