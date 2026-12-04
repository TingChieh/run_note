package com.tingchieh.runnote.server

import com.tingchieh.runnote.auth.OkHttpMobileAuthApi
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException

/** Marks the one request allowed to reach a server that is not (yet) the effective one. */
object ServerProbe

class ServerMismatchException(message: String) : IOException(message)

/**
 * Installed on the shared RunNote HTTP client: every request must target the origin that
 * [ServerConfigStore] currently names. After a server switch nothing — a stale session, an
 * in-flight retry, a queued upload — can reach the previous server, even if some caller still holds
 * its URL. The only exception is the connectivity probe for a candidate server, tagged
 * [ServerProbe], and only for a GET of the health endpoint.
 */
class ServerOriginGuard(private val effectiveUrl: () -> String) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val isProbe = request.tag(ServerProbe::class.java) != null &&
            request.method == "GET" &&
            request.url.encodedPath == OkHttpServerHealthChecker.PATH_HEALTH
        if (!isProbe) {
            val allowed = effectiveUrl().toHttpUrlOrNull()
            if (allowed == null || !sameOrigin(request.url, allowed)) {
                throw ServerMismatchException("请求的服务器与当前设置不一致")
            }
        }
        return chain.proceed(request)
    }

    companion object {
        fun sameOrigin(a: HttpUrl, b: HttpUrl): Boolean =
            a.scheme == b.scheme && a.host == b.host && a.port == b.port
    }
}

/**
 * The shared client for all RunNote API traffic (auth, companion data, uploads, health probe).
 * It keeps no cookies and no HTTP cache, so a server switch has nothing to clear here; the guard
 * pins every request to the effective server.
 */
fun runNoteHttpClient(effectiveUrl: () -> String): OkHttpClient =
    OkHttpMobileAuthApi.defaultHttpClient().newBuilder()
        .addInterceptor(ServerOriginGuard(effectiveUrl))
        .build()
