package io.smileinspector.ams.service

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Property
import jakarta.inject.Singleton
import jakarta.ws.rs.NotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.keycloak.admin.client.CreatedResponseUtil
import org.keycloak.admin.client.Keycloak
import org.keycloak.admin.client.resource.RealmResource
import org.keycloak.representations.idm.ClientRepresentation
import org.keycloak.representations.idm.IdentityProviderRepresentation
import java.net.URI
import java.util.UUID

private val logger = KotlinLogging.logger {}

data class KeycloakIdentityProvider(
    val alias: String,
    val issuerUrl: String,
    val authorizeUrl: String,
    val tokenUrl: String,
    val jwksUri: String,
    val userInfoUrl: String?,
    val clientId: String,
    val scopes: List<String>,
)

data class KeycloakEmbedClient(
    val clientId: String,
    val callbackUrls: List<String>,
    val logoutUrls: List<String>,
)

@Singleton
open class KeycloakExternalIdpService(
    private val keycloak: Keycloak?,
    @Property(name = "keycloak.base-url", defaultValue = "")
    baseUrl: String,
    @Property(name = "keycloak.realm", defaultValue = "main")
    private val realmName: String,
    @Property(name = "keycloak.first-broker-login-flow", defaultValue = "si-first-broker-login")
    private val firstBrokerLoginFlow: String,
    @Property(name = "keycloak.embed-browser-flow", defaultValue = "si-embed-browser")
    private val embedBrowserFlow: String,
    @Property(name = "keycloak.embed-login-theme", defaultValue = "smileinspector-login")
    private val loginTheme: String,
    @Property(name = "keycloak.embed-web-origins", defaultValue = "")
    embedWebOriginsRaw: String,
) {
    private val embedWebOrigins = embedWebOriginsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    open val enabled: Boolean get() = keycloak != null

    open val issuer: String = "${baseUrl.trimEnd('/')}/realms/$realmName"

    open suspend fun createIdentityProvider(
        alias: String,
        accountUid: UUID,
        issuerUrl: String,
        authorizeUrl: String,
        tokenUrl: String,
        jwksUri: String,
        clientId: String,
        clientSecret: String?,
        userInfoUrl: String?,
        scopes: List<String>,
    ) = admin { realm ->
        logger.info { "Creating Keycloak identity provider $alias for account $accountUid, issuer $issuerUrl" }
        val idp = IdentityProviderRepresentation().apply {
            this.alias = alias
            providerId = "oidc"
            isEnabled = true
            isTrustEmail = true
            isHideOnLogin = true
            isStoreToken = false
            isLinkOnly = false
            firstBrokerLoginFlowAlias = firstBrokerLoginFlow
            config = buildMap {
                put("issuer", issuerUrl)
                put("authorizationUrl", authorizeUrl)
                put("tokenUrl", tokenUrl)
                put("jwksUrl", jwksUri)
                put("useJwksUrl", "true")
                put("validateSignature", "true")
                put("clientId", clientId)
                put("clientAuthMethod", "client_secret_post")
                put("clientSecret", clientSecret.orEmpty())
                put("pkceEnabled", "true")
                put("pkceMethod", "S256")
                put("defaultScope", scopes.joinToString(" "))
                put("syncMode", "IMPORT")
                put(ACCOUNT_UID_CONFIG, accountUid.toString())
                userInfoUrl?.takeIf { it.isNotBlank() }?.let { put("userInfoUrl", it) }
            }
        }
        realm.identityProviders().create(idp).use { CreatedResponseUtil.getCreatedId(it) }
        Unit
    }

    open suspend fun deleteIdentityProvider(alias: String) = admin { realm ->
        logger.info { "Deleting Keycloak identity provider $alias" }
        ignoreNotFound { realm.identityProviders().get(alias).remove() }
        Unit
    }

    open suspend fun describeIdentityProvider(alias: String): KeycloakIdentityProvider? = admin { realm ->
        val idp = ignoreNotFound { realm.identityProviders().get(alias).toRepresentation() } ?: return@admin null
        val config = idp.config.orEmpty()
        KeycloakIdentityProvider(
            alias = alias,
            issuerUrl = config["issuer"].orEmpty(),
            authorizeUrl = config["authorizationUrl"].orEmpty(),
            tokenUrl = config["tokenUrl"].orEmpty(),
            jwksUri = config["jwksUrl"].orEmpty(),
            userInfoUrl = config["userInfoUrl"]?.ifBlank { null },
            clientId = config["clientId"].orEmpty(),
            scopes = config["defaultScope"].orEmpty().split(" ").filter { it.isNotBlank() },
        )
    }

    open suspend fun createClient(
        clientId: String,
        identityProviderAlias: String,
        callbackUrls: List<String>,
        logoutUrls: List<String>,
        viewerUrl: String?,
    ) = admin { realm ->
        logger.info { "Creating Keycloak embed client $clientId for identity provider $identityProviderAlias" }
        val webOrigins = (callbackUrls + listOfNotNull(viewerUrl)).mapNotNull(::originOf) + embedWebOrigins
        val client = ClientRepresentation().apply {
            this.clientId = clientId
            isEnabled = true
            protocol = "openid-connect"
            isPublicClient = true
            isStandardFlowEnabled = true
            isImplicitFlowEnabled = false
            isDirectAccessGrantsEnabled = false
            isServiceAccountsEnabled = false
            redirectUris = callbackUrls
            this.webOrigins = webOrigins.distinct()
            attributes = mapOf(
                "pkce.code.challenge.method" to "S256",
                "post.logout.redirect.uris" to logoutUrls.joinToString("##"),
                "login_theme" to loginTheme,
                CLIENT_IDP_ATTRIBUTE to identityProviderAlias,
            )
            authenticationFlowBindingOverrides = mapOf("browser" to embedBrowserFlowId(realm))
        }
        realm.clients().create(client).use { CreatedResponseUtil.getCreatedId(it) }
        Unit
    }

    open suspend fun deleteEmbedClient(clientId: String) = admin { realm ->
        val client = realm.clients().findByClientId(clientId).firstOrNull() ?: return@admin
        logger.info { "Deleting Keycloak embed client $clientId" }
        ignoreNotFound { realm.clients().get(client.id).remove() }
        Unit
    }

    open suspend fun describeEmbedClient(clientId: String): KeycloakEmbedClient? = admin { realm ->
        val client = realm.clients().findByClientId(clientId).firstOrNull() ?: return@admin null
        KeycloakEmbedClient(
            clientId = clientId,
            callbackUrls = client.redirectUris.orEmpty(),
            logoutUrls = client.attributes?.get("post.logout.redirect.uris").orEmpty()
                .split("##").filter { it.isNotBlank() },
        )
    }

    private fun embedBrowserFlowId(realm: RealmResource): String =
        realm.flows().flows.firstOrNull { it.alias == embedBrowserFlow }?.id
            ?: error("Keycloak realm $realmName has no $embedBrowserFlow flow; run the realm bootstrap")

    private suspend fun <T> admin(block: (RealmResource) -> T): T {
        val realm = checkNotNull(keycloak) { "Keycloak admin client is not configured" }.realm(realmName)
        return withContext(Dispatchers.IO) { block(realm) }
    }

    private inline fun <T> ignoreNotFound(block: () -> T): T? =
        try {
            block()
        } catch (e: NotFoundException) {
            null
        }

    private fun originOf(url: String): String? = runCatching {
        val uri = URI.create(url)
        if (uri.scheme.isNullOrBlank() || uri.host.isNullOrBlank()) null
        else "${uri.scheme}://${uri.host}${if (uri.port == -1) "" else ":${uri.port}"}"
    }.getOrNull()

    companion object {
        const val ACCOUNT_UID_CONFIG = "si.accountUid"
        const val CLIENT_IDP_ATTRIBUTE = "si.external.idp"
        private const val EMBED_CLIENT_PREFIX = "embed-"

        fun embedClientId(accountUid: UUID): String = "$EMBED_CLIENT_PREFIX${accountUid.toString().take(8)}"
    }
}
