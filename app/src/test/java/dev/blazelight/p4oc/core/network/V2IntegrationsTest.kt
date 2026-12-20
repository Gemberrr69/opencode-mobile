package dev.blazelight.p4oc.core.network

import dev.blazelight.p4oc.data.accounts.AccountMethod
import dev.blazelight.p4oc.data.accounts.OAuthStatus
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V2IntegrationsTest {
    private val requests = mutableListOf<Pair<Request, String>>()

    private fun integrations(respond: (Request) -> String): V2Integrations {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = request.body?.let { Buffer().also(it::writeTo).readUtf8() }.orEmpty()
            requests += request to body
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(respond(request).toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
        return V2Integrations(V2Http("http://v2.test", client, Json), "/home/me/project")
    }

    @Test
    fun `lists integrations with sign-in methods and connections`() = runTest {
        val accounts = integrations {
            """
            {"location":{},"data":[
              {"id":"openai","name":"OpenAI","methods":[
                {"id":"chatgpt","type":"oauth","label":"ChatGPT Plus/Pro"},
                {"type":"key","label":"API key"},
                {"type":"env","names":["OPENAI_API_KEY"]}
              ],"connections":[
                {"type":"credential","id":"crd_1","label":"me@example.com","method":"oauth"}
              ]},
              {"id":"google","name":"Google","methods":[{"type":"key"}],"connections":[
                {"type":"env","name":"GEMINI_API_KEY","status":{"status":"needs_auth","message":"expired"}}
              ]}
            ]}
            """.trimIndent()
        }.list()

        val openai = accounts.first { it.id == "openai" }
        assertEquals(listOf(AccountMethod.OAuth("chatgpt", "ChatGPT Plus/Pro"), AccountMethod.Key("API key")), openai.methods)
        assertEquals("crd_1", openai.connections.single().credentialId)
        val google = accounts.first { it.id == "google" }
        assertNull(google.connections.single().credentialId)
        assertTrue(google.connections.single().needsSignInAgain)
        assertEquals("/home/me/project", requests.single().first.url.queryParameter("location[directory]"))
    }

    @Test
    fun `oauth attempt is started, polled and completed on its own route`() = runTest {
        val accounts = integrations { request ->
            when {
                request.method == "POST" && request.url.encodedPath.endsWith("/connect/oauth") ->
                    """{"location":{},"data":{"attemptID":"con_1","url":"https://auth.example/x",
                    "instructions":"Sign in","mode":"auto","paste":true,"time":{"created":1,"expires":2}}}"""
                request.method == "GET" -> """{"location":{},"data":{"status":"complete","time":{"created":1,"expires":2}}}"""
                else -> ""
            }
        }
        val attempt = accounts.startOAuth("openai", AccountMethod.OAuth("chatgpt", "ChatGPT"))
        assertEquals("con_1", attempt.attemptId)
        assertFalse(attempt.needsCode)
        assertTrue(attempt.acceptsPastedRedirect)
        assertEquals("""{"methodID":"chatgpt"}""", requests.last().second)

        assertEquals(OAuthStatus.Complete, accounts.oauthStatus(attempt))
        accounts.completeOAuth(attempt, "http://localhost:1455/cb?code=1")
        assertEquals("/api/integration/openai/connect/oauth/con_1/complete", requests.last().first.url.encodedPath)
    }

    @Test
    fun `api key and sign out use the integration and credential routes`() = runTest {
        val accounts = integrations { "" }
        accounts.connectKey("google", "secret")
        assertEquals("/api/integration/google/connect/key", requests.last().first.url.encodedPath)
        assertEquals("""{"key":"secret"}""", requests.last().second)

        accounts.disconnect(dev.blazelight.p4oc.data.accounts.AccountConnection("crd_9", "x"))
        assertEquals("DELETE", requests.last().first.method)
        assertEquals("/api/credential/crd_9", requests.last().first.url.encodedPath)
    }
}
