package dev.blazelight.p4oc.core.connect

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import java.net.URI
import java.net.URLDecoder

/**
 * Everything needed to connect to a server, as carried by a QR code or a link:
 * `opencode-mobile://connect?url=<server>&user=<login>&password=<password>&name=<label>`.
 */
data class ConnectLink(
    val url: String,
    val username: String?,
    val password: String?,
    val name: String?,
)

object ConnectLinks {
    const val SCHEME = "opencode-mobile"
    const val HOST = "connect"

    private val _pending = MutableStateFlow<ConnectLink?>(null)

    /** A link waiting to be applied by the connect screen. */
    val pending: StateFlow<ConnectLink?> = _pending.asStateFlow()

    fun offer(link: ConnectLink) {
        _pending.value = link
    }

    fun consume(): ConnectLink? = _pending.getAndUpdate { null }

    /**
     * Parses a scanned or opened value. Accepts the `opencode-mobile://connect` link and, as a
     * convenience, a bare `http(s)://` server address (login and password are then typed by hand).
     */
    @Suppress("ReturnCount")
    fun parse(raw: String?): ConnectLink? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val uri = runCatching { URI(text) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme == "http" || scheme == "https") {
            if (uri.host.isNullOrBlank()) return null
            return ConnectLink(url = text, username = null, password = null, name = null)
        }
        if (scheme != SCHEME || uri.host?.lowercase() != HOST) return null
        val params = parseQuery(uri.rawQuery)
        val url = params["url"]?.takeIf { it.isNotBlank() } ?: return null
        val parsedUrl = runCatching { URI(url) }.getOrNull() ?: return null
        if (parsedUrl.scheme?.lowercase() !in setOf("http", "https") || parsedUrl.host.isNullOrBlank()) return null
        return ConnectLink(
            url = url,
            username = (params["user"] ?: params["username"])?.takeIf { it.isNotBlank() },
            password = (params["password"] ?: params["pass"])?.takeIf { it.isNotEmpty() },
            name = params["name"]?.takeIf { it.isNotBlank() },
        )
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrEmpty()) return emptyMap()
        return rawQuery.split('&').mapNotNull { pair ->
            if (pair.isEmpty()) return@mapNotNull null
            val key = pair.substringBefore('=')
            val value = pair.substringAfter('=', missingDelimiterValue = "")
            decode(key) to decode(value)
        }.toMap()
    }

    private fun decode(value: String): String = URLDecoder.decode(value, Charsets.UTF_8.name())
}
