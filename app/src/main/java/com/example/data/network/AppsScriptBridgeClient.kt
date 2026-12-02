package com.example.data.network

import com.example.security.InputSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.TlsVersion
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class BridgePingResult(
    val ok: Boolean,
    val accountEmail: String? = null,
    val error: String? = null
)

data class BridgeSendResult(
    val ok: Boolean,
    val error: String? = null
)

data class RemoteReply(
    val email: String,
    val snippet: String,
    val receivedAt: Long
)

data class BridgeRepliesResult(
    val ok: Boolean,
    val replies: List<RemoteReply> = emptyList(),
    val error: String? = null
)

data class SheetLeadRow(
    val companyName: String,
    val districtName: String,
    val industry: String,
    val contactRole: String,
    val email: String,
    val website: String = "",
    val sourceUrl: String = "",
    val phone: String = ""
)

data class SheetFetchResult(
    val ok: Boolean,
    val rows: List<SheetLeadRow> = emptyList(),
    val error: String? = null
)

/**
 * Hardened HTTPS-only network client for Google Apps Script Search, Sheet sync, & Gmail Bridge.
 * Enforces TLS 1.2/1.3, host allowlisting, and Secret Bearer Token authentication.
 */
class AppsScriptBridgeClient {
    private val modernTlsSpec = ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
        .tlsVersions(TlsVersion.TLS_1_3, TlsVersion.TLS_1_2)
        .build()

    private val client = OkHttpClient.Builder()
        .connectionSpecs(listOf(modernTlsSpec))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun ping(webhookUrl: String, bearerToken: String): BridgePingResult = withContext(Dispatchers.IO) {
        val validUrl = InputSanitizer.validateBridgeUrl(webhookUrl).getOrElse { err ->
            return@withContext BridgePingResult(ok = false, error = err.message)
        }
        val token = bearerToken.trim()
        if (token.length < 12) {
            return@withContext BridgePingResult(
                ok = false,
                error = "Bearer Secret Token (min 12 chars) is required."
            )
        }
        val payload = JSONObject()
            .put("action", "ping")
            .put("bearerToken", token)
        executePost(validUrl, token, payload).fold(
            onSuccess = { json ->
                val ok = json.optBoolean("ok", false)
                BridgePingResult(
                    ok = ok,
                    accountEmail = json.optString("account").takeIf { it.isNotBlank() }?.let {
                        InputSanitizer.sanitizeText(it, 120)
                    },
                    error = if (ok) null else InputSanitizer.sanitizeText(json.optString("error", "Bridge returned ok=false"), 160)
                )
            },
            onFailure = { err ->
                BridgePingResult(ok = false, error = err.localizedMessage ?: "TLS/Network error")
            }
        )
    }

    suspend fun searchDistrictLeads(
        webhookUrl: String,
        bearerToken: String,
        district: String,
        industryQuery: String = "manufacturing factory industrial estate corporate"
    ): SheetFetchResult = withContext(Dispatchers.IO) {
        val validUrl = InputSanitizer.validateBridgeUrl(webhookUrl).getOrElse { err ->
            return@withContext SheetFetchResult(ok = false, error = err.message)
        }
        val token = bearerToken.trim()
        if (token.length < 12) {
            return@withContext SheetFetchResult(
                ok = false,
                error = "Configure your Bridge Bearer Secret Token in Setup first."
            )
        }
        val cleanDistrict = InputSanitizer.sanitizeText(district, 80)
        val payload = JSONObject()
            .put("action", "searchLeads")
            .put("district", cleanDistrict)
            .put("industry", InputSanitizer.sanitizeText(industryQuery, 120))
            .put("bearerToken", token)

        executePost(validUrl, token, payload).fold(
            onSuccess = { json ->
                val ok = json.optBoolean("ok", false)
                if (!ok) {
                    return@withContext SheetFetchResult(
                        ok = false,
                        error = InputSanitizer.sanitizeText(json.optString("error", "Auto discovery failed"), 160)
                    )
                }
                val rows = parseLeadsArray(json.optJSONArray("leads"), cleanDistrict)
                SheetFetchResult(ok = true, rows = rows)
            },
            onFailure = { err ->
                SheetFetchResult(ok = false, error = err.localizedMessage ?: "Network/rate-limit error")
            }
        )
    }

    suspend fun fetchLeadsFromBridge(
        webhookUrl: String,
        bearerToken: String,
        district: String
    ): SheetFetchResult = withContext(Dispatchers.IO) {
        val validUrl = InputSanitizer.validateBridgeUrl(webhookUrl).getOrElse { err ->
            return@withContext SheetFetchResult(ok = false, error = err.message)
        }
        val token = bearerToken.trim()
        if (token.length < 12) {
            return@withContext SheetFetchResult(
                ok = false,
                error = "Configure your Bridge Bearer Secret Token in Settings first."
            )
        }
        val cleanDistrict = InputSanitizer.sanitizeText(district, 80)
        val payload = JSONObject()
            .put("action", "fetchLeads")
            .put("district", cleanDistrict)
            .put("bearerToken", token)

        executePost(validUrl, token, payload).fold(
            onSuccess = { json ->
                val ok = json.optBoolean("ok", false)
                if (!ok) {
                    return@withContext SheetFetchResult(
                        ok = false,
                        error = InputSanitizer.sanitizeText(json.optString("error", "Sheet sync failed"), 160)
                    )
                }
                val rows = parseLeadsArray(json.optJSONArray("leads"), cleanDistrict)
                SheetFetchResult(ok = true, rows = rows)
            },
            onFailure = { err ->
                SheetFetchResult(ok = false, error = err.localizedMessage ?: "Network error")
            }
        )
    }

    private fun parseLeadsArray(arr: JSONArray?, fallbackDistrict: String): List<SheetLeadRow> {
        if (arr == null) return emptyList()
        return buildList {
            val limit = minOf(arr.length(), InputSanitizer.MAX_IMPORT_ROWS)
            for (i in 0 until limit) {
                val obj = arr.optJSONObject(i) ?: continue
                val email = InputSanitizer.sanitizeEmail(obj.optString("email")) ?: continue
                val company = InputSanitizer.sanitizeText(obj.optString("companyName"), 120)
                if (company.isEmpty()) continue
                add(
                    SheetLeadRow(
                        companyName = company,
                        districtName = InputSanitizer.sanitizeText(obj.optString("districtName"), 60).ifEmpty { fallbackDistrict },
                        industry = InputSanitizer.sanitizeText(obj.optString("industry"), 80).ifEmpty { "Manufacturing & Corporate" },
                        contactRole = InputSanitizer.sanitizeText(obj.optString("contactRole"), 80).ifEmpty { "HR & Finance" },
                        email = email,
                        website = InputSanitizer.sanitizeDisplayUrl(obj.optString("website")),
                        sourceUrl = InputSanitizer.sanitizeDisplayUrl(obj.optString("sourceUrl")),
                        phone = InputSanitizer.sanitizePhone(obj.optString("phone"))
                    )
                )
            }
        }
    }

    suspend fun fetchPublishedSheetCsv(sheetUrl: String): Result<String> = withContext(Dispatchers.IO) {
        val validUrl = InputSanitizer.validateSheetSyncUrl(sheetUrl).getOrElse { err ->
            return@withContext Result.failure(err)
        }
        return@withContext try {
            val request = Request.Builder()
                .url(validUrl)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${response.code}"))
                }
                if (raw.length > InputSanitizer.MAX_IMPORT_BYTES) {
                    return@withContext Result.failure(IllegalStateException("Sheet CSV exceeds 2 MB limit."))
                }
                Result.success(raw)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendEmail(
        webhookUrl: String,
        bearerToken: String,
        to: String,
        subject: String,
        body: String,
        companyName: String,
        district: String
    ): BridgeSendResult = withContext(Dispatchers.IO) {
        val validUrl = InputSanitizer.validateBridgeUrl(webhookUrl).getOrElse { err ->
            return@withContext BridgeSendResult(ok = false, error = err.message)
        }
        val token = bearerToken.trim()
        if (token.length < 12) {
            return@withContext BridgeSendResult(ok = false, error = "Missing Bridge Bearer Token")
        }
        val cleanEmail = InputSanitizer.sanitizeEmail(to)
            ?: return@withContext BridgeSendResult(ok = false, error = "Invalid recipient email")
        val payload = JSONObject()
            .put("action", "send")
            .put("bearerToken", token)
            .put("to", cleanEmail)
            .put("subject", subject.replace("\r", "").replace("\n", " "))
            .put("body", body)
            .put("companyName", InputSanitizer.sanitizeText(companyName, 120))
            .put("district", InputSanitizer.sanitizeText(district, 60))

        executePost(validUrl, token, payload).fold(
            onSuccess = { json ->
                val ok = json.optBoolean("ok", false)
                BridgeSendResult(
                    ok = ok,
                    error = if (ok) null else InputSanitizer.sanitizeText(json.optString("error", "Send failed"), 160)
                )
            },
            onFailure = { err ->
                BridgeSendResult(ok = false, error = err.localizedMessage ?: "Network error")
            }
        )
    }

    suspend fun checkReplies(
        webhookUrl: String,
        bearerToken: String,
        emails: List<String>
    ): BridgeRepliesResult = withContext(Dispatchers.IO) {
        val validUrl = InputSanitizer.validateBridgeUrl(webhookUrl).getOrElse { err ->
            return@withContext BridgeRepliesResult(ok = false, error = err.message)
        }
        val token = bearerToken.trim()
        if (token.length < 12) {
            return@withContext BridgeRepliesResult(ok = false, error = "Missing Bridge Bearer Token")
        }
        val emailArray = JSONArray()
        emails.mapNotNull { InputSanitizer.sanitizeEmail(it) }.forEach { emailArray.put(it) }
        val payload = JSONObject()
            .put("action", "checkReplies")
            .put("bearerToken", token)
            .put("emails", emailArray)

        executePost(validUrl, token, payload).fold(
            onSuccess = { json ->
                val ok = json.optBoolean("ok", false)
                if (!ok) {
                    return@withContext BridgeRepliesResult(
                        ok = false,
                        error = InputSanitizer.sanitizeText(json.optString("error", "Reply sync failed"), 160)
                    )
                }
                val arr = json.optJSONArray("replies") ?: JSONArray()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val email = InputSanitizer.sanitizeEmail(item.optString("email")) ?: continue
                        val snippet = InputSanitizer.sanitizeText(item.optString("snippet"), 280)
                        val ts = item.optLong("receivedAt", System.currentTimeMillis())
                        add(RemoteReply(email = email, snippet = snippet, receivedAt = ts))
                    }
                }
                BridgeRepliesResult(ok = true, replies = list)
            },
            onFailure = { err ->
                BridgeRepliesResult(ok = false, error = err.localizedMessage ?: "Network error")
            }
        )
    }

    private fun executePost(url: String, bearerToken: String, payload: JSONObject): Result<JSONObject> {
        return try {
            val body = payload.toString().toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $bearerToken")
                .header("X-RiskPulse-Client", "android-hardened")
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return Result.failure(IllegalStateException("HTTP ${response.code}"))
                }
                if (raw.length > InputSanitizer.MAX_IMPORT_BYTES) {
                    return Result.failure(IllegalStateException("Response payload too large."))
                }
                Result.success(JSONObject(raw))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
