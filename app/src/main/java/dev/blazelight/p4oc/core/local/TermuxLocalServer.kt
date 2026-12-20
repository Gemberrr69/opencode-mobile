package dev.blazelight.p4oc.core.local

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import dev.blazelight.p4oc.core.log.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Runs OpenCode on the phone itself, inside Termux, so the app works without a computer.
 *
 * Termux provides the Linux environment OpenCode needs (shell, git, ripgrep); the `opencode`
 * package is installed there once with [SETUP_COMMAND]. After that the app starts the server
 * through Termux's RUN_COMMAND service and connects to it on [URL].
 */
object TermuxLocalServer {
    private const val TAG = "TermuxLocalServer"

    const val TERMUX_PACKAGE = "com.termux"
    const val PERMISSION_RUN_COMMAND = "com.termux.permission.RUN_COMMAND"
    const val PORT = 4096
    const val URL = "http://127.0.0.1:$PORT"
    const val USERNAME = "opencode"
    const val TERMUX_DOWNLOAD_URL = "https://github.com/termux/termux-app/releases/latest"

    /**
     * Pasted into Termux once: installs OpenCode and git, and allows this app to start commands
     * in Termux (`allow-external-apps`).
     */
    const val SETUP_COMMAND =
        "pkg update -y && pkg install -y opencode git && mkdir -p ~/.termux && " +
            "(grep -qx 'allow-external-apps=true' ~/.termux/termux.properties 2>/dev/null || " +
            "echo 'allow-external-apps=true' >> ~/.termux/termux.properties) && " +
            "termux-reload-settings && echo 'OpenCode is ready'"

    private const val RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"
    private const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"
    private const val EXTRA_PATH = "com.termux.RUN_COMMAND_PATH"
    private const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
    private const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
    private const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
    private const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"
    private const val EXTRA_LABEL = "com.termux.RUN_COMMAND_LABEL"

    // Keep the new terminal session in the background and don't bring Termux to the front.
    private const val SESSION_ACTION_STAY_IN_APP = "3"
    private const val TERMUX_PREFIX = "/data/data/com.termux/files"
    private const val BASH = "$TERMUX_PREFIX/usr/bin/bash"
    private const val HOME = "$TERMUX_PREFIX/home"

    private const val PROBE_INTERVAL_MS = 1_500L
    private const val START_TIMEOUT_MS = 90_000L

    private val probeClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    enum class ServerState { NotRunning, Running, WrongPassword }

    sealed interface StartResult {
        data object Started : StartResult
        data object WrongPassword : StartResult
        data object TimedOut : StartResult
        data object NotAllowed : StartResult
    }

    fun isTermuxInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun hasRunCommandPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, PERMISSION_RUN_COMMAND) == PackageManager.PERMISSION_GRANTED

    fun openTermux(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(TERMUX_PACKAGE) ?: return false
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    /** The shell script that starts the server; [password] contains only letters and digits. */
    internal fun serveScript(password: String): String {
        require(password.all(Char::isLetterOrDigit)) { "Local server password must be alphanumeric" }
        return "command -v opencode >/dev/null || " +
            "{ echo 'OpenCode is not installed. Run the setup command from the app first.'; exit 1; }; " +
            "termux-wake-lock 2>/dev/null; " +
            "export OPENCODE_PASSWORD=$password OPENCODE_SERVER_PASSWORD=$password; " +
            "exec opencode serve --hostname 127.0.0.1 --port $PORT"
    }

    /** Checks whether an OpenCode server already answers on [URL] and accepts [password]. */
    suspend fun probe(password: String): ServerState = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$URL/api/info")
            .header("Authorization", Credentials.basic(USERNAME, password))
            .build()
        try {
            probeClient.newCall(request).execute().use { response ->
                if (response.code == HTTP_UNAUTHORIZED) ServerState.WrongPassword else ServerState.Running
            }
        } catch (_: IOException) {
            ServerState.NotRunning
        }
    }

    /**
     * Starts the server in a Termux session unless one is already running, then waits until it
     * answers. Termux must be installed, set up with [SETUP_COMMAND], and the RUN_COMMAND
     * permission granted.
     */
    suspend fun start(context: Context, password: String): StartResult {
        when (probe(password)) {
            ServerState.Running -> return StartResult.Started
            ServerState.WrongPassword -> return StartResult.WrongPassword
            ServerState.NotRunning -> Unit
        }
        val intent = Intent(ACTION_RUN_COMMAND)
            .setClassName(TERMUX_PACKAGE, RUN_COMMAND_SERVICE)
            .putExtra(EXTRA_PATH, BASH)
            .putExtra(EXTRA_ARGUMENTS, arrayOf("-lc", serveScript(password)))
            .putExtra(EXTRA_WORKDIR, HOME)
            .putExtra(EXTRA_BACKGROUND, false)
            .putExtra(EXTRA_SESSION_ACTION, SESSION_ACTION_STAY_IN_APP)
            .putExtra(EXTRA_LABEL, "OpenCode server")
        try {
            context.startService(intent)
        } catch (e: SecurityException) {
            AppLog.w(TAG, "Termux refused RUN_COMMAND", e)
            return StartResult.NotAllowed
        } catch (e: IllegalStateException) {
            AppLog.w(TAG, "Could not start the Termux service", e)
            return StartResult.NotAllowed
        }
        val deadline = System.currentTimeMillis() + START_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            delay(PROBE_INTERVAL_MS)
            when (probe(password)) {
                ServerState.Running -> return StartResult.Started
                ServerState.WrongPassword -> return StartResult.WrongPassword
                ServerState.NotRunning -> Unit
            }
        }
        return StartResult.TimedOut
    }

    private const val HTTP_UNAUTHORIZED = 401
}
