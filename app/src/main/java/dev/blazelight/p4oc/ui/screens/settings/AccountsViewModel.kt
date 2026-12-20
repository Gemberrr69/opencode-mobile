package dev.blazelight.p4oc.ui.screens.settings

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.blazelight.p4oc.R
import dev.blazelight.p4oc.core.log.AppLog
import dev.blazelight.p4oc.data.accounts.AccountConnection
import dev.blazelight.p4oc.data.accounts.AccountMethod
import dev.blazelight.p4oc.data.accounts.OAuthAttempt
import dev.blazelight.p4oc.data.accounts.OAuthStatus
import dev.blazelight.p4oc.data.accounts.ProviderAccount
import dev.blazelight.p4oc.data.workspace.WorkspaceClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import retrofit2.HttpException

/** A failure shown to the user: a translated summary plus the server's own words, if any. */
data class AccountsError(@StringRes val message: Int, val detail: String? = null)

data class AccountKeyDialog(val providerId: String, val providerName: String, val saving: Boolean = false)

data class AccountOAuthDialog(
    val providerName: String,
    val attempt: OAuthAttempt,
    val waitsForBrowser: Boolean,
    val submitting: Boolean = false,
)

data class AccountsUiState(
    val isLoading: Boolean = true,
    val loadError: AccountsError? = null,
    val actionError: AccountsError? = null,
    val accounts: List<ProviderAccount> = emptyList(),
    val query: String = "",
    val canDisconnect: Boolean = false,
    val keyDialog: AccountKeyDialog? = null,
    val oauthDialog: AccountOAuthDialog? = null,
    /** Name of the provider just signed in to, for a short confirmation. */
    val signedIn: String? = null,
) {
    val visibleAccounts: List<ProviderAccount>
        get() {
            val needle = query.trim()
            val matching = if (needle.isEmpty()) {
                accounts
            } else {
                accounts.filter { it.name.contains(needle, ignoreCase = true) || it.id.contains(needle, ignoreCase = true) }
            }
            return matching.sortedWith(
                compareByDescending<ProviderAccount> { it.isConnected }
                    .thenBy { POPULAR_PROVIDERS.indexOf(it.id).let { index -> if (index < 0) Int.MAX_VALUE else index } }
                    .thenBy { it.name.lowercase() }
            )
        }

    private companion object {
        val POPULAR_PROVIDERS = listOf(
            "opencode", "openai", "anthropic", "google", "github-copilot", "openrouter", "deepseek", "xai",
            "mistral", "groq",
        )
    }
}

class AccountsViewModel(
    private val workspaceClient: WorkspaceClient,
) : ViewModel() {
    private companion object {
        const val TAG = "AccountsViewModel"
        const val POLL_INTERVAL_MS = 2_000L
        val errorJson = Json { ignoreUnknownKeys = true }
    }

    private val _uiState = MutableStateFlow(AccountsUiState())
    val uiState: StateFlow<AccountsUiState> = _uiState.asStateFlow()
    private var pollJob: Job? = null

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = it.accounts.isEmpty(), loadError = null) }
            try {
                val accounts = workspaceClient.providerAccounts
                val list = accounts.list()
                _uiState.update {
                    it.copy(isLoading = false, accounts = list, canDisconnect = accounts.canDisconnect)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e(TAG, "Failed to load provider accounts")
                _uiState.update {
                    it.copy(isLoading = false, loadError = AccountsError(R.string.accounts_load_failed, e.serverMessage()))
                }
            }
        }
    }

    fun setQuery(query: String) = _uiState.update { it.copy(query = query) }

    fun dismissError() = _uiState.update { it.copy(actionError = null) }

    fun dismissSignedIn() = _uiState.update { it.copy(signedIn = null) }

    fun openKeyDialog(account: ProviderAccount) =
        _uiState.update { it.copy(keyDialog = AccountKeyDialog(account.id, account.name), actionError = null) }

    fun dismissKeyDialog() = _uiState.update { it.copy(keyDialog = null) }

    fun submitKey(key: String) {
        val dialog = _uiState.value.keyDialog ?: return
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(keyDialog = dialog.copy(saving = true), actionError = null) }
            try {
                workspaceClient.providerAccounts.connectKey(dialog.providerId, trimmed)
                _uiState.update { it.copy(keyDialog = null, signedIn = dialog.providerName) }
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e(TAG, "Failed to save provider key")
                _uiState.update {
                    it.copy(
                        keyDialog = dialog.copy(saving = false),
                        actionError = AccountsError(R.string.accounts_key_failed, e.serverMessage()),
                    )
                }
            }
        }
    }

    fun startOAuth(account: ProviderAccount, method: AccountMethod.OAuth) {
        viewModelScope.launch {
            _uiState.update { it.copy(actionError = null) }
            try {
                val accounts = workspaceClient.providerAccounts
                val attempt = accounts.startOAuth(account.id, method)
                val waits = accounts.reportsOAuthStatus && !attempt.needsCode
                _uiState.update { it.copy(oauthDialog = AccountOAuthDialog(account.name, attempt, waits)) }
                if (waits) pollOAuth(attempt)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e(TAG, "Failed to start provider sign-in")
                _uiState.update {
                    it.copy(actionError = AccountsError(R.string.accounts_oauth_start_failed, e.serverMessage()))
                }
            }
        }
    }

    /** Sends the code the provider showed, or (with none) confirms an automatic sign-in finished. */
    fun submitOAuth(code: String?) {
        val dialog = _uiState.value.oauthDialog ?: return
        val trimmed = code?.trim()?.takeIf(String::isNotEmpty)
        viewModelScope.launch {
            _uiState.update { it.copy(oauthDialog = dialog.copy(submitting = true), actionError = null) }
            try {
                workspaceClient.providerAccounts.completeOAuth(dialog.attempt, trimmed)
                if (dialog.waitsForBrowser) {
                    // A pasted redirect is reported through the attempt status, which is still polled.
                    _uiState.update { it.copy(oauthDialog = dialog.copy(submitting = false)) }
                } else {
                    finishOAuth(dialog.providerName)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e(TAG, "Failed to complete provider sign-in")
                _uiState.update {
                    it.copy(
                        oauthDialog = dialog.copy(submitting = false),
                        actionError = AccountsError(R.string.accounts_oauth_failed, e.serverMessage()),
                    )
                }
            }
        }
    }

    fun cancelOAuth() {
        val dialog = _uiState.value.oauthDialog ?: return
        pollJob?.cancel()
        _uiState.update { it.copy(oauthDialog = null) }
        viewModelScope.launch {
            runCatching { workspaceClient.providerAccounts.cancelOAuth(dialog.attempt) }
                .onFailure { if (it is CancellationException) throw it }
        }
    }

    fun disconnect(account: ProviderAccount, connection: AccountConnection) {
        viewModelScope.launch {
            _uiState.update { it.copy(actionError = null) }
            try {
                workspaceClient.providerAccounts.disconnect(connection)
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e(TAG, "Failed to remove provider sign-in for ${account.id}")
                _uiState.update {
                    it.copy(actionError = AccountsError(R.string.accounts_disconnect_failed, e.serverMessage()))
                }
            }
        }
    }

    private fun pollOAuth(attempt: OAuthAttempt) {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (true) {
                delay(POLL_INTERVAL_MS)
                if (_uiState.value.oauthDialog?.attempt != attempt) return@launch
                val status = try {
                    workspaceClient.providerAccounts.oauthStatus(attempt)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.w(TAG, "Sign-in status check failed", e)
                    continue
                }
                when (status) {
                    OAuthStatus.Pending -> Unit
                    OAuthStatus.Complete -> {
                        finishOAuth(_uiState.value.oauthDialog?.providerName.orEmpty())
                        return@launch
                    }
                    OAuthStatus.Expired -> {
                        _uiState.update {
                            it.copy(oauthDialog = null, actionError = AccountsError(R.string.accounts_oauth_expired))
                        }
                        return@launch
                    }
                    is OAuthStatus.Failed -> {
                        _uiState.update {
                            it.copy(
                                oauthDialog = null,
                                actionError = AccountsError(R.string.accounts_oauth_failed, status.message.ifBlank { null }),
                            )
                        }
                        return@launch
                    }
                }
            }
        }
    }

    private fun finishOAuth(providerName: String) {
        pollJob?.cancel()
        _uiState.update { it.copy(oauthDialog = null, signedIn = providerName) }
        load()
    }

    /** The message an OpenCode server put in an error response, when it sent one. */
    private fun Exception.serverMessage(): String? {
        val body = (this as? HttpException)?.response()?.errorBody()?.string()?.takeIf(String::isNotBlank)
            ?: return null
        val parsed = runCatching { errorJson.parseToJsonElement(body) as? JsonObject }.getOrNull()
        val message = parsed?.let { json ->
            (json["message"] as? JsonPrimitive)?.contentOrNull
                ?: ((json["data"] as? JsonObject)?.get("message") as? JsonPrimitive)?.contentOrNull
                ?: ((json["error"] as? JsonObject)?.get("message") as? JsonPrimitive)?.contentOrNull
        }
        return (message ?: body).take(MAX_DETAIL_LENGTH)
    }
}

private const val MAX_DETAIL_LENGTH = 300
