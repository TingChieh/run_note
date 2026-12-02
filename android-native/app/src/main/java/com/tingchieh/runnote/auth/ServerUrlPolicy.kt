package com.tingchieh.runnote.auth

import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * Validates and normalizes the RunNote server origin URL.
 *
 * Non-loopback hosts always require HTTPS. HTTP is permitted only on loopback addresses
 * (localhost, 127.0.0.1, 10.0.2.2) when [allowDebugLoopbackHttp] is true (debug builds).
 */
object ServerUrlPolicy {

    data class ValidationResult(
        val valid: Boolean,
        val normalizedUrl: String? = null,
        val reason: String? = null,
    )

    fun isLoopbackHost(host: String?): Boolean {
        if (host == null) return false
        val lower = host.trim().lowercase(Locale.ROOT)
        return lower == "localhost" || lower == "127.0.0.1" || lower == "10.0.2.2"
    }

    fun validate(rawUrl: String?, allowDebugLoopbackHttp: Boolean): ValidationResult {
        val trimmed = rawUrl?.trim()?.trimEnd('/').orEmpty()
        if (trimmed.isEmpty()) {
            return ValidationResult(valid = false, reason = "请输入服务器地址")
        }
        val uri = try {
            URI(trimmed)
        } catch (_: URISyntaxException) {
            return ValidationResult(valid = false, reason = "服务器地址格式不正确")
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.isEmpty()) {
            return ValidationResult(valid = false, reason = "服务器地址缺少主机名")
        }
        if (uri.rawUserInfo != null || uri.rawFragment != null || uri.rawQuery != null) {
            return ValidationResult(valid = false, reason = "服务器地址不能包含账号信息、参数或锚点")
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
        if (allowDebugLoopbackHttp && scheme == "http" && loopback) {
            return ValidationResult(valid = true, normalizedUrl = formatOrigin(scheme, host, port))
        }
        return ValidationResult(valid = false, reason = "请使用 HTTPS 服务器地址")
    }

    private fun formatOrigin(scheme: String, host: String, port: Int): String {
        if (port == -1 || (scheme == "https" && port == 443) || (scheme == "http" && port == 80)) {
            return "$scheme://$host"
        }
        return "$scheme://$host:$port"
    }
}
