package com.tingchieh.runnote.auth

import com.tingchieh.runnote.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ServerUrlPolicyTest {

    private fun expectedVersionCode(version: String): Int {
        val pattern = Regex("""^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(?:-(alpha|beta|rc)\.([1-9][0-9]*))?$""")
        val match = pattern.matchEntire(version)
            ?: throw AssertionError("versions/app must be valid SemVer: $version")
        val major = match.groupValues[1].toInt()
        val minor = match.groupValues[2].toInt()
        val patch = match.groupValues[3].toInt()
        val stage = match.groupValues[4]
        val preNum = match.groupValues[5].toIntOrNull()
        val stageCode = when (stage) {
            "" -> 999
            "alpha" -> 100 + preNum!!
            "beta" -> 200 + preNum!!
            "rc" -> 300 + preNum!!
            else -> throw AssertionError("Unsupported prerelease stage: $stage")
        }
        return major * 10_000_000 + minor * 100_000 + patch * 1_000 + stageCode
    }

    @Test
    fun appVersionMatchesAppVersionSource() {
        val repoRoot = File(System.getProperty("runnote.repoRoot") ?: "..")
        val appVersion = File(repoRoot, "versions/app").readText().trim()
        assertEquals(appVersion, BuildConfig.VERSION_NAME)
        assertEquals(expectedVersionCode(appVersion), BuildConfig.VERSION_CODE)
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

    @Test
    fun requiresAnAbsoluteHttpsOrHttpUrlWithHost() {
        for (raw in listOf("run.example.com", "//run.example.com", "ftp://run.example.com", "javascript:alert(1)", "https://", "https:///x")) {
            val result = ServerUrlPolicy.validate(raw, allowDebugLoopbackHttp = true)
            assertFalse("Expected invalid for $raw", result.valid)
            assertTrue("Expected a reason for $raw", !result.reason.isNullOrBlank())
        }
        assertEquals("请填写完整地址，以 https:// 开头", ServerUrlPolicy.validate("run.example.com", true).reason)
        assertEquals("仅支持 https:// 地址", ServerUrlPolicy.validate("ftp://run.example.com", true).reason)
    }

    @Test
    fun rejectsEmbeddedCredentialsFragmentsQueriesAndMalformedInput() {
        assertEquals(
            "服务器地址不能包含账号或密码",
            ServerUrlPolicy.validate("https://user@run.example.com", false).reason,
        )
        assertFalse(ServerUrlPolicy.validate("https://user:secret@run.example.com/", false).valid)
        assertFalse(ServerUrlPolicy.validate("https://run.example.com/#", false).valid)
        assertFalse(ServerUrlPolicy.validate("https://run.example.com/?", false).valid)
        assertFalse(ServerUrlPolicy.validate("https://run example.com", false).valid)
        assertFalse(ServerUrlPolicy.validate("https://run.example.com:99999", false).valid)
        assertFalse(ServerUrlPolicy.validate("https://run.example.com:0", false).valid)
        assertFalse(ServerUrlPolicy.validate("https://[::1", false).valid)
        assertFalse(ServerUrlPolicy.validate(null, false).valid)
    }

    @Test
    fun normalizesCaseTrailingSlashesWhitespaceAndDefaultPorts() {
        assertEquals("https://run.example.com", ServerUrlPolicy.normalizeOrNull("  HTTPS://RUN.Example.COM//  ", false))
        assertEquals("https://run.example.com:8443", ServerUrlPolicy.normalizeOrNull("https://run.example.com:8443/", false))
        assertEquals("http://localhost", ServerUrlPolicy.normalizeOrNull("http://localhost:80/", true))
        assertEquals("http://10.0.2.2:8000", ServerUrlPolicy.normalizeOrNull("http://10.0.2.2:8000///", true))
        assertNull(ServerUrlPolicy.normalizeOrNull("https://run.example.com/api/", false))
    }

    @Test
    fun cleartextIsOnlyEverLoopbackInDebugAndIsFlagged() {
        val loopback = ServerUrlPolicy.validate("http://127.0.0.1:8000", allowDebugLoopbackHttp = true)
        assertTrue(loopback.valid)
        assertTrue(loopback.cleartext)
        assertFalse(ServerUrlPolicy.validate("https://run.example.com", false).cleartext)

        // Remote HTTP is refused in every build type, with a reason that names the HTTPS rule.
        for (url in listOf("http://run.example.com", "http://192.168.1.10", "http://10.0.2.3:8000", "http://localhost.example.com")) {
            for (debug in listOf(true, false)) {
                val result = ServerUrlPolicy.validate(url, allowDebugLoopbackHttp = debug)
                assertFalse("Expected $url rejected (debug=$debug)", result.valid)
            }
        }
        assertEquals(
            "必须使用 HTTPS；HTTP 仅限本机或模拟器调试地址",
            ServerUrlPolicy.validate("http://run.example.com", true).reason,
        )
        assertEquals("正式版仅支持 HTTPS 服务器地址", ServerUrlPolicy.validate("http://localhost:8000", false).reason)
    }

    @Test
    fun internationalizedDomainNamesGetAnActionablePunycodeMessage() {
        val result = ServerUrlPolicy.validate("https://跑步.example", allowDebugLoopbackHttp = false)
        assertFalse(result.valid)
        assertEquals("域名需使用 Punycode（xn--）形式，例如 https://xn--4lw574e.example", result.reason)
        assertEquals(
            "域名需使用 Punycode（xn--）形式，例如 https://xn--bcher-kva.example:8443",
            ServerUrlPolicy.validate("https://Bücher.example:8443/", false).reason,
        )
        assertEquals("服务器地址不能包含账号或密码", ServerUrlPolicy.validate("https://user@跑步.example", false).reason)
        // The suggested form is itself accepted.
        assertEquals("https://xn--4lw574e.example", ServerUrlPolicy.normalizeOrNull("https://xn--4lw574e.example", false))
        // ASCII hosts that are not valid host names say why, instead of "missing host".
        assertEquals(
            "主机名无效：只能包含字母、数字、连字符（-）和点（.）",
            ServerUrlPolicy.validate("https://run_note.example.com", false).reason,
        )
        assertEquals("服务器地址缺少主机名", ServerUrlPolicy.validate("https:///x", false).reason)
    }

    @Test
    fun smartInputNormalizesBareHostPortAndTrailingSlashesToHttps() {
        val bare = ServerUrlPolicy.normalizeInput("run.example.com", allowDebugLoopbackHttp = false)
        assertTrue(bare.valid)
        assertEquals("https://run.example.com", bare.normalizedUrl)
        assertFalse(bare.cleartext)

        val withPort = ServerUrlPolicy.normalizeInput("Run.Example.com:8443///", allowDebugLoopbackHttp = false)
        assertTrue(withPort.valid)
        assertEquals("https://run.example.com:8443", withPort.normalizedUrl)

        val defaultPort = ServerUrlPolicy.normalizeInput("run.example.com:443/", allowDebugLoopbackHttp = false)
        assertTrue(defaultPort.valid)
        assertEquals("https://run.example.com", defaultPort.normalizedUrl)
    }

    @Test
    fun smartInputNormalizesDebugLoopbackToHttpAndRejectsReleaseLoopback() {
        for (raw in listOf("localhost", "localhost:8000/", "127.0.0.1:8000", "10.0.2.2:8000///")) {
            val debugResult = ServerUrlPolicy.normalizeInput(raw, allowDebugLoopbackHttp = true)
            assertTrue("Expected debug smart input valid for $raw", debugResult.valid)
            assertTrue("Expected cleartext HTTP for $raw", debugResult.cleartext)
            assertTrue(debugResult.normalizedUrl!!.startsWith("http://"))

            val releaseResult = ServerUrlPolicy.normalizeInput(raw, allowDebugLoopbackHttp = false)
            assertFalse("Expected release smart input rejected for $raw", releaseResult.valid)
            assertEquals("正式版不能使用本机回环地址", releaseResult.reason)
        }
        assertEquals("http://localhost", ServerUrlPolicy.normalizeInput("localhost:80/", true).normalizedUrl)
    }

    @Test
    fun smartInputStillRejectsPathQueryFragmentCredentialsInvalidPortsNonLoopbackHttpAndUnicode() {
        assertFalse(ServerUrlPolicy.normalizeInput("run.example.com/api", true).valid)
        assertEquals("请填写站点根地址，不要包含路径", ServerUrlPolicy.normalizeInput("run.example.com/api", true).reason)
        assertFalse(ServerUrlPolicy.normalizeInput("run.example.com?foo=bar", true).valid)
        assertFalse(ServerUrlPolicy.normalizeInput("run.example.com#frag", true).valid)
        assertEquals("服务器地址不能包含账号或密码", ServerUrlPolicy.normalizeInput("user:pass@run.example.com", true).reason)
        assertFalse(ServerUrlPolicy.normalizeInput("run.example.com:0", true).valid)
        assertFalse(ServerUrlPolicy.normalizeInput("run.example.com:99999", true).valid)
        assertFalse(ServerUrlPolicy.normalizeInput("http://run.example.com", true).valid)
        assertFalse(ServerUrlPolicy.normalizeInput("http://192.168.1.50:8000", true).valid)
        assertFalse(ServerUrlPolicy.normalizeInput("ftp://run.example.com", true).valid)
        assertFalse(ServerUrlPolicy.normalizeInput("javascript:alert(1)", true).valid)
        assertFalse(ServerUrlPolicy.normalizeInput("//run.example.com", true).valid)

        val unicode = ServerUrlPolicy.normalizeInput("跑步.example", allowDebugLoopbackHttp = false)
        assertFalse(unicode.valid)
        assertEquals("域名需使用 Punycode（xn--）形式，例如 https://xn--4lw574e.example", unicode.reason)

        val punycode = ServerUrlPolicy.normalizeInput("xn--4lw574e.example", allowDebugLoopbackHttp = false)
        assertTrue(punycode.valid)
        assertEquals("https://xn--4lw574e.example", punycode.normalizedUrl)
    }
}
