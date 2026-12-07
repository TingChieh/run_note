package com.tingchieh.runnote.auth

import java.net.IDN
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

    /**
     * Smart input normalization for the server settings form.
     *
     * Accepts a bare host (with optional port/trailing slash) and adds `https://`, or `http://` for
     * loopback / emulator hosts when [allowDebugLoopbackHttp] is true. Release builds still reject
     * loopback hosts and HTTP; paths, queries, fragments, credentials, invalid ports, and non-ASCII
     * hosts are still rejected by [validate].
     */
    fun normalizeInput(rawInput: String?, allowDebugLoopbackHttp: Boolean): ValidationResult {
        val trimmed = rawInput?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return ValidationResult(valid = false, reason = "请输入服务器地址")
        }
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) {
            return ValidationResult(valid = false, reason = "服务器地址格式不正确")
        }
        if (trimmed.startsWith("//") || trimmed.contains("://")) {
            return validate(trimmed, allowDebugLoopbackHttp)
        }
        val authorityPart = trimmed.substringBefore('/').substringBefore('?').substringBefore('#')
        val colonIdx = authorityPart.indexOf(':')
        if (colonIdx > 0 && '@' !in authorityPart) {
            val beforeColon = authorityPart.substring(0, colonIdx)
            val afterColon = authorityPart.substring(colonIdx + 1)
            val looksLikePort = afterColon.isNotEmpty() && afterColon.all { it.isDigit() }
            if (
                !looksLikePort &&
                '.' !in beforeColon &&
                !isLoopbackHost(beforeColon) &&
                SCHEME_PREFIX.matches(beforeColon)
            ) {
                return validate(trimmed, allowDebugLoopbackHttp)
            }
        }
        val hostCandidate = if ('@' in authorityPart) {
            ""
        } else {
            val portStart = authorityPart.lastIndexOf(':').takeIf { idx ->
                idx >= 0 && authorityPart.substring(idx + 1).let { it.isNotEmpty() && it.all(Char::isDigit) }
            }
            if (portStart == null) authorityPart else authorityPart.substring(0, portStart)
        }
        val scheme = if (allowDebugLoopbackHttp && isLoopbackHost(hostCandidate)) "http" else "https"
        return validate("$scheme://$trimmed", allowDebugLoopbackHttp)
    }

    fun validate(rawUrl: String?, allowDebugLoopbackHttp: Boolean): ValidationResult {
        val trimmed = rawUrl?.trim()?.trimEnd('/').orEmpty()
        if (trimmed.isEmpty()) {
            return ValidationResult(valid = false, reason = "请输入服务器地址")
        }
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) {
            return ValidationResult(valid = false, reason = "服务器地址格式不正确")
        }
        nonAsciiHostReason(trimmed)?.let { return ValidationResult(valid = false, reason = it) }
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
            val authority = uri.rawAuthority
            val reason = if (authority.isNullOrEmpty()) {
                "服务器地址缺少主机名"
            } else {
                "主机名无效：只能包含字母、数字、连字符（-）和点（.）"
            }
            return ValidationResult(valid = false, reason = reason)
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

    private val AUTHORITY = Regex("^([A-Za-z][A-Za-z0-9+.-]*)://([^/?#]*)")
    private val SCHEME_PREFIX = Regex("^[A-Za-z][A-Za-z0-9+.-]*$")

    /**
     * Internationalized domain names must be entered in their ASCII (Punycode) form; say so, with
     * the converted address when it can be computed, instead of a generic "missing host".
     */
    private fun nonAsciiHostReason(url: String): String? {
        val match = AUTHORITY.find(url) ?: return null
        val authority = match.groupValues[2]
        if (authority.none { it.code > 0x7F }) return null
        if ('@' in authority) return "服务器地址不能包含账号或密码"
        val portStart = authority.lastIndexOf(':').takeIf { idx -> idx >= 0 && authority.substring(idx + 1).all { it.isDigit() } }
        val name = if (portStart == null) authority else authority.substring(0, portStart)
        val portSuffix = if (portStart == null) "" else authority.substring(portStart)
        val ascii = runCatching { IDN.toASCII(name, IDN.USE_STD3_ASCII_RULES).lowercase(Locale.ROOT) }.getOrNull()
            ?.takeIf { it.isNotBlank() && it.all { c -> c.code <= 0x7F } }
        val scheme = match.groupValues[1].lowercase(Locale.ROOT)
        return if (ascii != null) {
            "域名需使用 Punycode（xn--）形式，例如 $scheme://$ascii$portSuffix"
        } else {
            "域名包含无法转换的字符，请填写 Punycode（xn--）形式的地址"
        }
    }

    private fun formatOrigin(scheme: String, host: String, port: Int): String {
        if (port == -1 || (scheme == "https" && port == 443) || (scheme == "http" && port == 80)) {
            return "$scheme://$host"
        }
        return "$scheme://$host:$port"
    }
}
