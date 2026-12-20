package dev.blazelight.p4oc.core.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.IOException
import java.security.GeneralSecurityException

/**
 * Encrypted credential storage backed by EncryptedSharedPreferences.
 *
 * All passwords are stored encrypted using AES256-GCM with keys managed
 * by the Android Keystore. Credentials are keyed by server URL to support
 * multiple saved servers.
 *
 * This is the SOLE authority for password storage. No passwords should be
 * persisted in DataStore, ServerConfig, or RecentServer JSON.
 */
class CredentialStore private constructor(
    private val prefs: SharedPreferences,
) {

    constructor(context: Context) : this(
        createWithRecovery(
            create = { createEncryptedPreferences(context) },
            reset = { context.deleteSharedPreferences(FILE_NAME) },
        ),
    )

    internal constructor(
        context: Context,
        createPreferences: (Context) -> SharedPreferences,
        deletePreferences: (Context) -> Unit,
    ) : this(
        createWithRecovery(
            create = { createPreferences(context) },
            reset = { deletePreferences(context) },
        ),
    )

    companion object {
        private const val FILE_NAME = "p4oc_credentials"
        private const val KEY_ACTIVE_PASSWORD = "active_password"
        private fun serverPasswordKey(url: String): String = "server_password:$url"

        private fun createEncryptedPreferences(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()

            return EncryptedSharedPreferences.create(
                context,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }

        private fun createWithRecovery(
            create: () -> SharedPreferences,
            reset: () -> Unit,
        ): SharedPreferences = try {
            create()
        } catch (_: GeneralSecurityException) {
            reset()
            create()
        } catch (_: IOException) {
            reset()
            create()
        }
    }

    // ── Active connection password ──────────────────────────────────────

    /**
     * Store the password for the currently active connection.
     * This is the password used by ConnectionManager for auth interceptors.
     */
    fun setActivePassword(password: String?) {
        prefs.edit().apply {
            if (password != null) {
                putString(KEY_ACTIVE_PASSWORD, password)
            } else {
                remove(KEY_ACTIVE_PASSWORD)
            }
            apply()
        }
    }

    /**
     * Get the active connection password. Used during auto-reconnect
     * and by ConnectionManager to build auth interceptors.
     */
    fun getActivePassword(): String? = prefs.getString(KEY_ACTIVE_PASSWORD, null)

    /**
     * Clear the active connection password (e.g., on disconnect or logout).
     */
    fun clearActivePassword() {
        prefs.edit().remove(KEY_ACTIVE_PASSWORD).apply()
    }

    // ── Per-server passwords (for recent servers) ───────────────────────

    /**
     * Store a password associated with a specific server URL.
     * Used for the recent servers list so users can reconnect without re-entering.
     */
    fun setServerPassword(serverUrl: String, password: String?) {
        prefs.edit().apply {
            val key = serverPasswordKey(serverUrl)
            if (password != null) {
                putString(key, password)
            } else {
                remove(key)
            }
            apply()
        }
    }

    /**
     * Retrieve the stored password for a specific server URL.
     */
    fun getServerPassword(serverUrl: String): String? {
        return prefs.getString(serverPasswordKey(serverUrl), null)
    }

    /**
     * Remove stored password for a server (e.g., when removing from recent servers list).
     */
    fun removeServerPassword(serverUrl: String) {
        prefs.edit().remove(serverPasswordKey(serverUrl)).apply()
    }

    /**
     * Clear all stored credentials. Used for logout/clear-all scenarios.
     */
    fun clearAll() {
        prefs.edit().clear().apply()
    }

    // ── OpenCode server running on this phone ───────────────────────────

    /**
     * The password the on-phone OpenCode server (started in Termux) is launched with.
     * Created on first use and kept, so a server that is already running stays reachable.
     */
    fun getOrCreateLocalServerPassword(): String {
        prefs.getString(KEY_LOCAL_SERVER_PASSWORD, null)?.let { return it }
        val random = java.security.SecureRandom()
        val password = buildString {
            repeat(LOCAL_PASSWORD_LENGTH) { append(LOCAL_PASSWORD_ALPHABET[random.nextInt(LOCAL_PASSWORD_ALPHABET.length)]) }
        }
        prefs.edit().putString(KEY_LOCAL_SERVER_PASSWORD, password).apply()
        return password
    }
}

private const val KEY_LOCAL_SERVER_PASSWORD = "local_server_password"
private const val LOCAL_PASSWORD_LENGTH = 24
// Letters and digits only: the password is placed in a shell command without quoting concerns.
private const val LOCAL_PASSWORD_ALPHABET = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
