package com.tingchieh.runnote.server

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException

class ServerHealthCheckerTest {

    private val effective = MockWebServer()
    private val candidate = MockWebServer()
    private lateinit var effectiveUrl: String
    private lateinit var candidateUrl: String
    private lateinit var client: OkHttpClient

    @Before
    fun setUp() {
        effective.start(InetAddress.getByName("127.0.0.1"), 0)
        candidate.start(InetAddress.getByName("127.0.0.1"), 0)
        effectiveUrl = "http://127.0.0.1:${effective.port}"
        candidateUrl = "http://127.0.0.1:${candidate.port}"
        client = runNoteHttpClient { effectiveUrl }
    }

    @After
    fun tearDown() {
        effective.shutdown()
        candidate.shutdown()
    }

    private fun checker(base: OkHttpClient = client, timeoutMs: Long = 2_000) =
        OkHttpServerHealthChecker(base, timeoutMs, Dispatchers.Unconfined)

    private fun check(url: String = candidateUrl, base: OkHttpClient = client, timeoutMs: Long = 2_000) =
        runBlocking { checker(base, timeoutMs).check(url) }

    private val healthy = """{"data":{"status":"ok","database":"connected","postgis":"enabled","schema":"current"},"error":null,"meta":{"request_id":"r"}}"""

    @Test
    fun healthyRunNoteServerPassesThroughTheSharedGuardedClient() {
        candidate.enqueue(MockResponse().setBody(healthy))
        assertEquals(HealthCheckResult.Healthy, check())
        val request = candidate.takeRequest()
        assertEquals("GET", request.method)
        assertEquals(OkHttpServerHealthChecker.PATH_HEALTH, request.path)
        assertEquals(0, effective.requestCount)
    }

    @Test
    fun notReadyRedirectErrorAndNonRunNoteResponsesFailVisibly() {
        candidate.enqueue(MockResponse().setResponseCode(503).setBody("""{"data":null,"error":{"code":"NOT_READY","message":"x"}}"""))
        assertTrue((check() as HealthCheckResult.Failed).message.contains("503"))

        candidate.enqueue(MockResponse().setResponseCode(301).setHeader("Location", "https://elsewhere.example.test/"))
        assertTrue((check() as HealthCheckResult.Failed).message.contains("重定向"))

        candidate.enqueue(MockResponse().setResponseCode(404))
        assertTrue((check() as HealthCheckResult.Failed).message.contains("404"))

        candidate.enqueue(MockResponse().setBody("<html>router login</html>"))
        assertTrue((check() as HealthCheckResult.Failed).message.contains("RunNote"))

        candidate.enqueue(MockResponse().setBody("""{"data":{"status":"degraded"}}"""))
        assertTrue(check() is HealthCheckResult.Failed)
    }

    @Test
    fun unreachableAndSlowServersFailWithinTheShortTimeout() {
        val closedPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        assertTrue(check("http://127.0.0.1:$closedPort") is HealthCheckResult.Failed)

        candidate.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val started = System.nanoTime()
        val result = check(timeoutMs = 300) as HealthCheckResult.Failed
        assertTrue("took too long", System.nanoTime() - started < 5_000_000_000L)
        assertEquals("连接服务器超时", result.message)
    }

    @Test
    fun untrustedCertificateIsReportedWithTheCaInstallHintAndNeverBypassed() {
        val tlsFailure = client.newBuilder()
            .addInterceptor { throw SSLHandshakeException("PKIX path building failed").apply { initCause(CertificateException("self-signed")) } }
            .build()
        val result = check(base = tlsFailure) as HealthCheckResult.Failed
        assertTrue(result.message.contains("CA 证书"))
        // The probe inherits the platform TLS stack: no custom trust manager or hostname verifier.
        val probeClient = OkHttpClient.Builder().build()
        assertEquals(probeClient.hostnameVerifier, client.hostnameVerifier)
        assertEquals(probeClient.x509TrustManager?.javaClass, client.x509TrustManager?.javaClass)
    }

    @Test
    fun guardAllowsOnlyTheTaggedHealthProbeToANonEffectiveServer() {
        // Untagged health request to the candidate: refused.
        assertThrows(ServerMismatchException::class.java) {
            client.newCall(Request.Builder().url("$candidateUrl${OkHttpServerHealthChecker.PATH_HEALTH}").build()).execute()
        }
        // Tagged, but not the health endpoint: refused.
        assertThrows(ServerMismatchException::class.java) {
            client.newCall(
                Request.Builder().url("$candidateUrl/api/v1/mobile/auth/login").tag(ServerProbe::class.java, ServerProbe).build(),
            ).execute()
        }
        assertEquals(0, candidate.requestCount)

        // The effective server is reachable as usual.
        effective.enqueue(MockResponse().setBody("{}"))
        client.newCall(Request.Builder().url("$effectiveUrl/api/v1/me").build()).execute().close()
        assertEquals(1, effective.requestCount)
    }

    @Test
    fun guardComparesSchemeHostAndPort() {
        val effectiveOrigin = "https://run.example.test"
        val guarded = runNoteHttpClient { effectiveOrigin }
        for (url in listOf("http://run.example.test/x", "https://run.example.test:8443/x", "https://evil.example.test/x")) {
            assertThrows(ServerMismatchException::class.java) {
                guarded.newCall(Request.Builder().url(url).build()).execute()
            }
        }
    }
}
