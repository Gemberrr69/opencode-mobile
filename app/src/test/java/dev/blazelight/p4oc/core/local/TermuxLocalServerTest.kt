package dev.blazelight.p4oc.core.local

import org.junit.Assert.assertTrue
import org.junit.Test

class TermuxLocalServerTest {
    @Test
    fun `serve script binds to localhost with the password`() {
        val script = TermuxLocalServer.serveScript("abc123")
        assertTrue(script.contains("OPENCODE_SERVER_PASSWORD=abc123"))
        assertTrue(script.endsWith("exec opencode serve --hostname 127.0.0.1 --port 4096"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `serve script refuses passwords that would need shell quoting`() {
        TermuxLocalServer.serveScript("a'; rm -rf ~")
    }

    @Test
    fun `setup command installs opencode and allows external apps`() {
        assertTrue(TermuxLocalServer.SETUP_COMMAND.contains("pkg install -y opencode"))
        assertTrue(TermuxLocalServer.SETUP_COMMAND.contains("allow-external-apps=true"))
    }
}
