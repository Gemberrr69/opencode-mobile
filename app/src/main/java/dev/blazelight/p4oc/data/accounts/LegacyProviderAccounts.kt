package dev.blazelight.p4oc.data.accounts

import dev.blazelight.p4oc.core.network.OpenCodeApi
import dev.blazelight.p4oc.data.remote.dto.AuthDto
import dev.blazelight.p4oc.data.remote.dto.OAuthCallbackRequest
import dev.blazelight.p4oc.data.remote.dto.ProviderAuthAuthorizeRequest
import java.io.IOException

/**
 * Legacy (v1) servers: every provider takes an API key through `PUT /auth/{id}`, and plugin
 * providers add browser sign-ins through the `/provider/{id}/oauth` routes, addressed by method index.
 */
internal class LegacyProviderAccounts(
    private val api: OpenCodeApi,
    private val directory: String?,
) : ProviderAccounts {
    override val canDisconnect: Boolean = false
    override val reportsOAuthStatus: Boolean = false

    override suspend fun list(): List<ProviderAccount> {
        val providers = api.getProviders(directory, workspace = null)
        val authMethods = runCatching { api.getProviderAuthMethods(directory, workspace = null) }
            .getOrDefault(emptyMap())
        val connected = providers.connected.toSet()
        return providers.all.map { provider ->
            val oauthMethods = authMethods[provider.id].orEmpty().withIndex()
                .filter { it.value.type == "oauth" }
                .map { AccountMethod.OAuth(it.index.toString(), it.value.label) }
            ProviderAccount(
                id = provider.id,
                name = provider.name,
                connections = if (provider.id in connected) listOf(AccountConnection(null, "")) else emptyList(),
                methods = oauthMethods + AccountMethod.Key(""),
            )
        }
    }

    override suspend fun connectKey(providerId: String, key: String) {
        if (!api.setAuth(providerId, AuthDto(type = "api", key = key))) {
            throw IOException("The server did not save the API key")
        }
    }

    override suspend fun startOAuth(providerId: String, method: AccountMethod.OAuth): OAuthAttempt {
        val authorization = api.authorizeProvider(
            providerId,
            ProviderAuthAuthorizeRequest(method.id.toInt()),
            directory,
            workspace = null,
        )
        return OAuthAttempt(
            providerId = providerId,
            method = method,
            attemptId = null,
            url = authorization.url,
            instructions = authorization.instructions,
            needsCode = authorization.method == "code",
        )
    }

    override suspend fun oauthStatus(attempt: OAuthAttempt): OAuthStatus = OAuthStatus.Pending

    override suspend fun completeOAuth(attempt: OAuthAttempt, code: String?) {
        val completed = api.oauthCallback(
            attempt.providerId,
            OAuthCallbackRequest(method = attempt.method.id.toInt(), code = code),
            directory,
            workspace = null,
        )
        if (!completed) throw IOException("The provider did not accept the sign-in")
    }

    override suspend fun cancelOAuth(attempt: OAuthAttempt) = Unit

    override suspend fun disconnect(connection: AccountConnection) {
        throw UnsupportedOperationException("This server can't remove sign-ins from the app")
    }
}
