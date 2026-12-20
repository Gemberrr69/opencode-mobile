package dev.blazelight.p4oc.core.network

import dev.blazelight.p4oc.data.accounts.AccountConnection
import dev.blazelight.p4oc.data.accounts.AccountMethod
import dev.blazelight.p4oc.data.accounts.OAuthAttempt
import dev.blazelight.p4oc.data.accounts.OAuthStatus
import dev.blazelight.p4oc.data.accounts.ProviderAccount
import dev.blazelight.p4oc.data.accounts.ProviderAccounts
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.IOException

/**
 * OpenCode v2 integrations: `/api/integration` lists providers with their sign-in methods and
 * stored connections; key and OAuth sign-ins store a credential on the server.
 */
internal class V2Integrations(
    private val http: V2Http,
    private val directory: String?,
) : ProviderAccounts {
    override val canDisconnect: Boolean = true
    override val reportsOAuthStatus: Boolean = true

    private fun location(): Map<String, String?> = mapOf("location[directory]" to directory)

    override suspend fun list(): List<ProviderAccount> {
        val data = http.request("GET", "api/integration", location()).data("api/integration")
        val items = data as? JsonArray ?: throw IOException("OpenCode v2 returned an invalid integration list")
        return items.mapNotNull { (it as? JsonObject)?.toAccount() }
    }

    override suspend fun connectKey(providerId: String, key: String) {
        http.request(
            "POST",
            "api/integration/$providerId/connect/key",
            location(),
            buildJsonObject { put("key", key) },
        )
    }

    override suspend fun startOAuth(providerId: String, method: AccountMethod.OAuth): OAuthAttempt {
        val path = "api/integration/$providerId/connect/oauth"
        val attempt = http.request("POST", path, location(), buildJsonObject { put("methodID", method.id) })
            .data(path) as? JsonObject ?: throw IOException("OpenCode v2 returned an invalid sign-in attempt")
        return OAuthAttempt(
            providerId = providerId,
            method = method,
            attemptId = attempt.string("attemptID") ?: throw IOException("Sign-in attempt has no id"),
            url = attempt.string("url").orEmpty(),
            instructions = attempt.string("instructions").orEmpty(),
            needsCode = attempt.string("mode") == "code",
            acceptsPastedRedirect = (attempt["paste"] as? JsonPrimitive)?.booleanOrNull == true,
            notice = attempt.string("notice"),
        )
    }

    override suspend fun oauthStatus(attempt: OAuthAttempt): OAuthStatus {
        val path = attemptPath(attempt)
        val status = http.request("GET", path, location()).data(path) as? JsonObject
            ?: throw IOException("OpenCode v2 returned an invalid sign-in status")
        return when (status.string("status")) {
            "complete" -> OAuthStatus.Complete
            "failed" -> OAuthStatus.Failed(status.string("message").orEmpty())
            "expired" -> OAuthStatus.Expired
            else -> OAuthStatus.Pending
        }
    }

    override suspend fun completeOAuth(attempt: OAuthAttempt, code: String?) {
        http.request(
            "POST",
            attemptPath(attempt) + "/complete",
            location(),
            buildJsonObject { code?.let { put("code", it) } },
        )
    }

    override suspend fun cancelOAuth(attempt: OAuthAttempt) {
        http.request("DELETE", attemptPath(attempt), location())
    }

    override suspend fun disconnect(connection: AccountConnection) {
        val id = connection.credentialId ?: throw IOException("This sign-in can't be removed from the app")
        http.request("DELETE", "api/credential/$id")
    }

    private fun attemptPath(attempt: OAuthAttempt): String {
        val attemptId = attempt.attemptId ?: throw IOException("Sign-in attempt has no id")
        return "api/integration/${attempt.providerId}/connect/oauth/$attemptId"
    }

    private fun JsonElement.data(path: String): JsonElement =
        (this as? JsonObject)?.get("data") ?: throw IOException("OpenCode v2 response for $path has no data")

    private fun JsonObject.toAccount(): ProviderAccount? {
        val id = string("id") ?: return null
        val methods = (this["methods"] as? JsonArray).orEmpty().mapNotNull { element ->
            val method = element as? JsonObject ?: return@mapNotNull null
            when (method.string("type")) {
                "key" -> AccountMethod.Key(method.string("label").orEmpty())
                "oauth" -> method.string("id")?.let { AccountMethod.OAuth(it, method.string("label").orEmpty()) }
                else -> null
            }
        }
        val connections = (this["connections"] as? JsonArray).orEmpty().mapNotNull { element ->
            val connection = element as? JsonObject ?: return@mapNotNull null
            val needsAuth = (connection["status"] as? JsonObject)?.string("status") == "needs_auth"
            when (connection.string("type")) {
                "credential" -> AccountConnection(
                    credentialId = connection.string("id"),
                    label = connection.string("label").orEmpty(),
                    needsSignInAgain = needsAuth,
                )
                "env" -> AccountConnection(
                    credentialId = null,
                    label = "$" + connection.string("name").orEmpty(),
                    needsSignInAgain = needsAuth,
                )
                else -> null
            }
        }
        return ProviderAccount(id = id, name = string("name") ?: id, connections = connections, methods = methods)
    }

    private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull
}
