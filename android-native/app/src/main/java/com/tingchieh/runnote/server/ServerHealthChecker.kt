package com.tingchieh.runnote.server

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

sealed interface HealthCheckResult {
    data object Healthy : HealthCheckResult
    data class Failed(val message: String) : HealthCheckResult
}

fun interface ServerHealthChecker {
    suspend fun check(serverUrl: String): HealthCheckResult
}

/**
 * Probes a candidate server's existing readiness endpoint (`GET /api/v1/health/ready`, the same
 * one deploys and the web app use) before the app switches to it.
 *
 * Built from the shared RunNote client (same TLS stack, connection pool, redirect policy and
 * [ServerOriginGuard]) with a short timeout. TLS is verified by the platform as for every other
 * request; a certificate the device does not trust fails the check.
 */
class OkHttpServerHealthChecker(
    baseClient: OkHttpClient,
    timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ServerHealthChecker {

    private val client = baseClient.newBuilder()
        .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
        .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
        .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun check(serverUrl: String): HealthCheckResult = withContext(ioDispatcher) {
        val url = "${serverUrl.trimEnd('/')}$PATH_HEALTH".toHttpUrlOrNull()
            ?: return@withContext HealthCheckResult.Failed("服务器地址格式不正确")
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            .tag(ServerProbe::class.java, ServerProbe)
            .get()
            .build()
        try {
            client.newCall(request).execute().use { response ->
                when {
                    response.isRedirect -> HealthCheckResult.Failed(
                        "服务器返回了重定向（HTTP ${response.code}），请填写最终的 HTTPS 站点地址",
                    )
                    response.code == 503 -> HealthCheckResult.Failed("服务器尚未就绪（HTTP 503），请稍后重试")
                    !response.isSuccessful -> HealthCheckResult.Failed(
                        "服务器健康检查失败（HTTP ${response.code}），请确认这是 RunNote 服务器",
                    )
                    isHealthyEnvelope(response.body?.string().orEmpty()) -> HealthCheckResult.Healthy
                    else -> HealthCheckResult.Failed("该地址没有返回 RunNote 健康检查结果，请确认这是 RunNote 服务器")
                }
            }
        } catch (ex: IOException) {
            HealthCheckResult.Failed(describe(ex))
        }
    }

    private fun isHealthyEnvelope(body: String): Boolean = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val data = root["data"] as? JsonObject ?: return false
        data["status"]?.jsonPrimitive?.contentOrNull == "ok"
    }.getOrDefault(false)

    private fun describe(ex: IOException): String {
        val chain = generateSequence<Throwable>(ex) { it.cause }.take(8).toList()
        return when {
            chain.any { it is CertificateException || it is SSLPeerUnverifiedException || it is SSLHandshakeException } ->
                "无法验证服务器证书。请使用受信任的证书（如 Let's Encrypt）；自签名证书需要其 CA 证书已在系统证书库中受信任"
            chain.any { it is SSLException } -> "与服务器建立安全连接失败"
            chain.any { it is UnknownHostException } -> "找不到该服务器，请检查地址或网络"
            chain.any { it is InterruptedIOException } -> "连接服务器超时"
            chain.any { it is ConnectException } -> "无法连接到服务器，请确认服务正在运行"
            else -> "无法连接服务器，请检查地址或网络"
        }
    }

    companion object {
        const val PATH_HEALTH = "/api/v1/health/ready"
        const val DEFAULT_TIMEOUT_MS = 5_000L
    }
}
