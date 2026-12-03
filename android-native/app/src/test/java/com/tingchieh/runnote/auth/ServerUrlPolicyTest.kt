package com.tingchieh.runnote.auth

import com.tingchieh.runnote.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ServerUrlPolicyTest {

    @Test
    fun appVersionMatchesUnifiedRootVersionSource() {
        val repoRoot = File(System.getProperty("runnote.repoRoot") ?: "..")
        val rootVersion = File(repoRoot, "VERSION").readText().trim()
        assertEquals(rootVersion, BuildConfig.VERSION_NAME)
        assertTrue(BuildConfig.VERSION_CODE > 20_000_000)
    }

    @Test
    fun acceptsHttpsOriginsAndNormalizesTrailingSlashesAndDefaultPort() {
        val result = ServerUrlPolicy.validate("https://Run.Example.com:443///", allowDebugLoopbackHttp = false)
        assertTrue(result.valid)
        assertEquals("https://run.example.com", result.normalizedUrl)

        val customPort = ServerUrlPolicy.validate("https://run.example.com:8443/", allowDebugLoopbackHttp = false)
        assertTrue(customPort.valid)
        assertEquals("https://run.example.com:8443", customPort.normalizedUrl)
    }

    @Test
    fun allowsLoopbackHttpOnlyInDebugMode() {
        for (url in listOf("http://10.0.2.2:8000", "http://127.0.0.1:8000/", "http://localhost:8000")) {
            val debugResult = ServerUrlPolicy.validate(url, allowDebugLoopbackHttp = true)
            assertTrue("Expected debug valid for $url", debugResult.valid)

            val releaseResult = ServerUrlPolicy.validate(url, allowDebugLoopbackHttp = false)
            assertFalse("Expected release invalid for $url", releaseResult.valid)
        }
    }

    @Test
    fun rejectsNonLoopbackHttpEvenInDebugMode() {
        val result = ServerUrlPolicy.validate("http://192.168.1.50:8000", allowDebugLoopbackHttp = true)
        assertFalse(result.valid)

        val publicHttp = ServerUrlPolicy.validate("http://run.example.com", allowDebugLoopbackHttp = true)
        assertFalse(publicHttp.valid)
    }

    @Test
    fun rejectsPathsQueriesFragmentsAndCredentials() {
        assertFalse(ServerUrlPolicy.validate("https://run.example.com/api", true).valid)
        assertFalse(ServerUrlPolicy.validate("https://run.example.com?foo=bar", true).valid)
        assertFalse(ServerUrlPolicy.validate("https://run.example.com#section", true).valid)
        assertFalse(ServerUrlPolicy.validate("https://user:pass@run.example.com", true).valid)
        assertFalse(ServerUrlPolicy.validate("   ", true).valid)
    }
}
