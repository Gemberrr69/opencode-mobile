package dev.blazelight.p4oc.core.connect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectLinkTest {
    @Test
    fun `parses full connect link`() {
        val link = ConnectLinks.parse(
            "opencode-mobile://connect?url=https%3A%2F%2Fexample.sslip.io&user=opencode&password=p%40ss%2B1&name=My%20box",
        )
        assertEquals(ConnectLink("https://example.sslip.io", "opencode", "p@ss+1", "My box"), link)
    }

    @Test
    fun `bare server address becomes url only link`() {
        assertEquals(
            ConnectLink("http://192.168.1.5:4096", null, null, null),
            ConnectLinks.parse("http://192.168.1.5:4096"),
        )
    }

    @Test
    fun `rejects unrelated values`() {
        assertNull(ConnectLinks.parse("hello"))
        assertNull(ConnectLinks.parse("opencode-mobile://connect?user=a"))
        assertNull(ConnectLinks.parse("opencode-mobile://connect?url=ftp%3A%2F%2Fx"))
        assertNull(ConnectLinks.parse("mailto:a@b.c"))
    }
}
