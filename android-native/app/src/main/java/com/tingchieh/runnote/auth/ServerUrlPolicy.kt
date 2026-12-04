package com.tingchieh.runnote.auth

import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * Validates and normalizes the RunNote server origin URL.
 *
 * The URL must be an absolute `https` origin: a host, an optional port, no credentials, path,
 * query or fragment. Trailing slashes, host case and the scheme's default port are normalized away
 * so that one server always has one spelling (session, cache account key and request guard compare
 * these strings).
 *
 * HTTP is accepted only for loopback / emulator hosts (localhost, 127.0.0.1, 10.0.2.2) and only
 * when [allowDebugLoopbackHttp] is true (debug builds, whose network security config permits
 * cleartext to exactly those hosts). Release builds require HTTPS everywhere. There is no option to
 * relax TLS: a self-signed certificate works only once the user installs and trusts its CA.
 */
object ServerUrlPolicy {

    data class ValidationResult(
        val valid: Boolean,
        val normalizedUrl: String? = null,
        val reason: String? = null,
    ) {
        /** True when the accepted URL is unencrypted HTTP (loopback debug only). */
        val cleartext: Boolean
            get() = normalizedUrl?.startsWith("http://") == true
    }

    fun isLoopbackHost(host: String?): Boolean {
        if (host == null) return false
        val lower = host.trim().lowercase(Locale.ROOT)
        return lower == "localhost" || lower == "127.0.0.1" || lower == "10.0.2.2"
    }

    /** The normalized origin, or null when [rawUrl] is not acceptable. */
    fun normalizeOrNull(rawUrl: String?, allowDebugLoopbackHttp: Boolean): String? =
        validate(rawUrl, allowDebugLoopbackHttp).takeIf { it.valid }?.normalizedUrl

    fun validate(rawUrl: String?, allowDebugLoopbackHttp: Boolean): ValidationResult {
        val trimmed = rawUrl?.trim()?.trimEnd('/').orEmpty()
        if (trimmed.isEmpty()) {
            return ValidationResult(valid = false, reason = "请输入服务器地址")
        }
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) {
            return ValidationResult(valid = false, reason = "服务器地址格式不正确")
        }
        val uri = try {
            URI(trimmed)
        } catch (_: URISyntaxException) {
            return ValidationResult(valid = false, reason = "服务器地址格式不正确")
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        if (scheme.isEmpty()) {
            return ValidationResult(valid = false, reason = "请填写完整地址，以 https:// 开头")
        }
        if (scheme != "https" && scheme != "http") {
            return ValidationResult(valid = false, reason = "仅支持 https:// 地址")
        }
        if (uri.rawUserInfo != null) {
            return ValidationResult(valid = false, reason = "服务器地址不能包含账号或密码")
        }
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.isEmpty()) {
            return ValidationResult(valid = false, reason = "服务器地址缺少主机名")
        }
        if (uri.rawFragment != null || uri.rawQuery != null) {
            return ValidationResult(valid = false, reason = "服务器地址不能包含参数或锚点（# ?）")
        }
        if (!uri.rawPath.isNullOrEmpty()) {
            return ValidationResult(valid = false, reason = "请填写站点根地址，不要包含路径")
        }
        val port = uri.port
        if (port < -1 || port == 0 || port > 65535) {
            return ValidationResult(valid = false, reason = "服务器端口无效")
        }
        val loopback = isLoopbackHost(host)
        if (scheme == "https") {
            if (!allowDebugLoopbackHttp && loopback) {
                return ValidationResult(valid = false, reason = "正式版不能使用本机回环地址")
            }
            return ValidationResult(valid = true, normalizedUrl = formatOrigin(scheme, host, port))
        }
        if (!loopback) {
            return ValidationResult(valid = false, reason = "必须使用 HTTPS；HTTP 仅限本机或模拟器调试地址")
        }
        if (!allowDebugLoopbackHttp) {
            return ValidationResult(valid = false, reason = "正式版仅支持 HTTPS 服务器地址")
        }
        return ValidationResult(valid = true, normalizedUrl = formatOrigin(scheme, host, port))
    }

    private fun formatOrigin(scheme: String, host: String, port: Int): String {
        if (port == -1 || (scheme == "https" && port == 443) || (scheme == "http" && port == 80)) {
            return "$scheme://$host"
        }
        return "$scheme://$host:$port"
    }
}
