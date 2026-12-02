package com.example.security

import java.net.URI

/**
 * Strict input sanitization & anti-poisoning validator for CSV/JSON imports,
 * Google Sheet & Apps Script search payloads, snippet extraction, and outbound URLs.
 */
object InputSanitizer {
    private val EMAIL_REGEX = Regex("^[a-zA-Z0-9._%+-]{1,64}@[a-zA-Z0-9.-]{1,189}\\.[a-zA-Z]{2,12}$")
    private val HTML_TAG_REGEX = Regex("<[^>]*>")
    private val DANGEROUS_URI_SCHEME_REGEX = Regex("(?i)(javascript|data|vbscript|file):")
    private val CONTROL_AND_BIDI_REGEX = Regex("[\\u0000-\\u001F\\u007F\\u202A-\\u202E\\u2066-\\u2069]")
    private val FORMULA_PREFIXES = charArrayOf('=', '+', '-', '@', '\t', '\r')

    private val ALLOWED_BRIDGE_HOSTS = setOf(
        "script.google.com",
        "script.googleusercontent.com"
    )

    private val ALLOWED_SHEET_HOSTS = setOf(
        "docs.google.com",
        "script.google.com",
        "script.googleusercontent.com"
    )

    const val MAX_IMPORT_BYTES = 2 * 1024 * 1024 // 2 MB cap against memory exhaustion
    const val MAX_IMPORT_ROWS = 5_000

    /**
     * Strips control characters, bidi overrides, HTML tags, dangerous URI schemes,
     * and neutralizes spreadsheet formula injection prefixes (=, +, -, @).
     */
    fun sanitizeText(raw: String, maxLength: Int = 180): String {
        var cleaned = raw
            .replace(CONTROL_AND_BIDI_REGEX, " ")
            .replace(HTML_TAG_REGEX, "")
            .replace(DANGEROUS_URI_SCHEME_REGEX, "")
            .trim()
            .replace(Regex("\\s+"), " ")

        while (cleaned.isNotEmpty() && cleaned.first() in FORMULA_PREFIXES) {
            cleaned = cleaned.drop(1).trimStart()
        }
        return cleaned.take(maxLength)
    }

    /**
     * Sanitizes discovered website or source URLs (http/https only, no XSS/script schemes).
     */
    fun sanitizeDisplayUrl(raw: String, maxLength: Int = 240): String {
        val cleaned = raw
            .replace(CONTROL_AND_BIDI_REGEX, "")
            .replace(HTML_TAG_REGEX, "")
            .trim()
        if (cleaned.isEmpty()) return ""
        if (DANGEROUS_URI_SCHEME_REGEX.containsMatchIn(cleaned)) return ""
        val withScheme = if (cleaned.startsWith("http://", true) || cleaned.startsWith("https://", true)) {
            cleaned
        } else if (cleaned.contains(".") && !cleaned.contains(" ")) {
            "https://$cleaned"
        } else {
            return ""
        }
        return try {
            val uri = URI(withScheme)
            val host = uri.host?.lowercase().orEmpty()
            if (host.isEmpty() || isPrivateOrLocalHost(host)) "" else uri.toString().take(maxLength)
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Sanitizes Indian / international business phone numbers without triggering CSV formulas.
     */
    fun sanitizePhone(raw: String, maxLength: Int = 24): String {
        val cleaned = raw
            .replace(CONTROL_AND_BIDI_REGEX, "")
            .replace(Regex("[^0-9+()\\-\\s]"), "")
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(maxLength)
        val digitCount = cleaned.count { it.isDigit() }
        return if (digitCount in 7..15) cleaned else ""
    }

    /**
     * Neutralizes formula injection specifically when exporting to CSV so Excel/Sheets
     * never evaluates an imported cell as an active formula.
     */
    fun neutralizeCsvFormulaCell(raw: String): String {
        val cleaned = raw
            .replace("\r", " ")
            .replace("\n", " ")
            .replace(CONTROL_AND_BIDI_REGEX, " ")
            .trim()
        return if (cleaned.isNotEmpty() && cleaned.first() in FORMULA_PREFIXES) {
            "'$cleaned"
        } else {
            cleaned
        }
    }

    /**
     * Validates and normalizes a corporate email address, blocking header/newline injection.
     */
    fun sanitizeEmail(raw: String): String? {
        if (raw.contains('\r') || raw.contains('\n')) return null
        val cleaned = raw
            .replace(CONTROL_AND_BIDI_REGEX, "")
            .trim()
            .lowercase()
        if (cleaned.length > 254) return null
        return if (EMAIL_REGEX.matches(cleaned)) cleaned else null
    }

    /**
     * Validates a Google Apps Script webhook URL against strict HTTPS and host allowlist.
     */
    fun validateBridgeUrl(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Webhook URL is empty."))
        return validateStrictHttpsUrl(trimmed, ALLOWED_BRIDGE_HOSTS, "Google Apps Script")
    }

    /**
     * Validates a Google Sheet CSV export or Apps Script URL against strict HTTPS and allowlist.
     */
    fun validateSheetSyncUrl(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Google Sheet URL is empty."))
        return validateStrictHttpsUrl(trimmed, ALLOWED_SHEET_HOSTS, "Google Sheets / Apps Script")
    }

    private fun validateStrictHttpsUrl(
        url: String,
        allowedHosts: Set<String>,
        label: String
    ): Result<String> {
        return try {
            val uri = URI(url)
            if (!uri.scheme.equals("https", ignoreCase = true)) {
                return Result.failure(IllegalArgumentException("Only HTTPS URLs are permitted (HTTP blocked)."))
            }
            val host = uri.host?.lowercase().orEmpty()
            if (host.isEmpty() || isPrivateOrLocalHost(host)) {
                return Result.failure(IllegalArgumentException("Local, private, or IP-literal hosts are blocked."))
            }
            val hostAllowed = allowedHosts.any { allowed ->
                host == allowed || host.endsWith(".$allowed")
            }
            if (!hostAllowed) {
                return Result.failure(
                    IllegalArgumentException("Host '$host' is not an allowlisted $label domain.")
                )
            }
            Result.success(uri.toString())
        } catch (_: Exception) {
            Result.failure(IllegalArgumentException("Malformed HTTPS URL."))
        }
    }

    private fun isPrivateOrLocalHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) return true
        val ipv4Regex = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
        if (ipv4Regex.matches(host) || host.contains(":")) return true
        return false
    }
}
