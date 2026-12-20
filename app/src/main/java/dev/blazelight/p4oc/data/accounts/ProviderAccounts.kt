package dev.blazelight.p4oc.data.accounts

/**
 * Signing in to AI providers (OpenAI, Gemini, Anthropic, GitHub Copilot, …) on the connected
 * OpenCode server, the same accounts `opencode auth login` manages on a computer.
 *
 * The credentials are stored by the server, not by the app. Legacy (v1) and v2 servers expose
 * different routes; [dev.blazelight.p4oc.data.workspace.WorkspaceClient.providerAccounts] picks
 * the implementation for the connected server.
 */
interface ProviderAccounts {
    /** Whether a stored sign-in can be removed from the app. */
    val canDisconnect: Boolean

    /** Whether a browser sign-in reports completion by itself (otherwise the user confirms it). */
    val reportsOAuthStatus: Boolean

    suspend fun list(): List<ProviderAccount>

    suspend fun connectKey(providerId: String, key: String)

    suspend fun startOAuth(providerId: String, method: AccountMethod.OAuth): OAuthAttempt

    suspend fun oauthStatus(attempt: OAuthAttempt): OAuthStatus

    /** Finishes a sign-in: with the code the provider showed, or with none for an automatic one. */
    suspend fun completeOAuth(attempt: OAuthAttempt, code: String?)

    suspend fun cancelOAuth(attempt: OAuthAttempt)

    suspend fun disconnect(connection: AccountConnection)
}

data class ProviderAccount(
    val id: String,
    val name: String,
    val connections: List<AccountConnection>,
    val methods: List<AccountMethod>,
) {
    val isConnected: Boolean get() = connections.isNotEmpty()
}

data class AccountConnection(
    /** Null when the sign-in can't be removed from the app, such as an environment variable. */
    val credentialId: String?,
    val label: String,
    val needsSignInAgain: Boolean = false,
)

sealed interface AccountMethod {
    val label: String

    /** Paste an API key. */
    data class Key(override val label: String) : AccountMethod

    /** Sign in in the browser. */
    data class OAuth(val id: String, override val label: String) : AccountMethod
}

data class OAuthAttempt(
    val providerId: String,
    val method: AccountMethod.OAuth,
    /** Null on legacy servers, which keep one pending sign-in per provider. */
    val attemptId: String?,
    val url: String,
    val instructions: String,
    /** The provider shows a code that has to be pasted back. */
    val needsCode: Boolean,
    /** An automatic sign-in that also accepts the browser's final address pasted as the code. */
    val acceptsPastedRedirect: Boolean = false,
    val notice: String? = null,
)

sealed interface OAuthStatus {
    data object Pending : OAuthStatus
    data object Complete : OAuthStatus
    data object Expired : OAuthStatus
    data class Failed(val message: String) : OAuthStatus
}
