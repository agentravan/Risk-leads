package com.example.data.backup

import com.example.data.db.DistrictEntity
import com.example.data.db.LeadEntity
import com.example.data.db.LeadStatus
import com.example.data.db.OutreachLogEntity
import com.example.data.db.ReplyEventEntity
import com.example.data.prefs.OutreachSettings
import com.example.domain.SubjectSelectionMode
import com.example.security.InputSanitizer
import com.example.security.KeystoreCryptoManager
import org.json.JSONArray
import org.json.JSONObject

data class FullBackupPayload(
    val districts: List<DistrictEntity>,
    val leads: List<LeadEntity>,
    val outreachLogs: List<OutreachLogEntity>,
    val replyEvents: List<ReplyEventEntity>,
    val settings: OutreachSettings
)

data class CsvImportOutcome(
    val newLeads: List<LeadEntity>,
    val newDistricts: List<String>,
    val skippedDuplicates: Int,
    val invalidRows: Int
)

object BackupExportManager {

    /**
     * Exports leads as RFC-4180 CSV with strict formula-injection neutralization (=, +, -, @).
     */
    fun exportLeadsToCsv(leads: List<LeadEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("Company Name,District,Industry,Contact Role,Email,Website,Phone,Source URL,Status,Subject Variant,Source")
        for (lead in leads) {
            sb.append(csvEscape(lead.companyName)).append(',')
            sb.append(csvEscape(lead.districtName)).append(',')
            sb.append(csvEscape(lead.industry)).append(',')
            sb.append(csvEscape(lead.contactRole)).append(',')
            sb.append(csvEscape(lead.email)).append(',')
            sb.append(csvEscape(lead.website)).append(',')
            sb.append(csvEscape(lead.phone)).append(',')
            sb.append(csvEscape(lead.sourceUrl)).append(',')
            sb.append(csvEscape(lead.status.label)).append(',')
            sb.append(csvEscape(lead.subjectVariantUsed.orEmpty())).append(',')
            sb.append(csvEscape(lead.source))
            sb.appendLine()
        }
        return sb.toString()
    }

    /**
     * Parses CSV/TSV rows with size bounds, XSS/formula sanitization, strict email validation,
     * and blind-indexed deduplication.
     */
    fun parseLeadsFromCsv(
        csvText: String,
        fallbackDistrict: String,
        existingEmailHashes: Set<String>,
        filterDistrict: String? = null
    ): CsvImportOutcome {
        if (csvText.length > InputSanitizer.MAX_IMPORT_BYTES) {
            return CsvImportOutcome(emptyList(), emptyList(), 0, 1)
        }
        val lines = csvText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(InputSanitizer.MAX_IMPORT_ROWS + 1)
            .toList()
        if (lines.isEmpty()) {
            return CsvImportOutcome(emptyList(), emptyList(), 0, 0)
        }

        val seenHashes = existingEmailHashes.toMutableSet()
        val parsedLeads = mutableListOf<LeadEntity>()
        val discoveredDistricts = linkedSetOf<String>()
        var skipped = 0
        var invalid = 0

        val firstCells = parseCsvLine(lines.first()).map { it.lowercase() }
        val hasHeader = firstCells.any {
            it.contains("company") || it.contains("email") || it.contains("district")
        }
        val dataLines = if (hasHeader) lines.drop(1) else lines

        for (line in dataLines) {
            val cols = parseCsvLine(line)
            if (cols.size < 2) {
                invalid++
                continue
            }
            val emailIdx = cols.indexOfFirst { InputSanitizer.sanitizeEmail(it) != null }
            if (emailIdx == -1) {
                invalid++
                continue
            }
            val cleanEmail = InputSanitizer.sanitizeEmail(cols[emailIdx]) ?: run {
                invalid++
                continue
            }
            val hash = KeystoreCryptoManager.blindIndexEmail(cleanEmail)
            if (hash in seenHashes) {
                skipped++
                continue
            }

            val rawCompany = cols.getOrNull(0).orEmpty()
            val company = InputSanitizer.sanitizeText(rawCompany, 120).ifEmpty {
                InputSanitizer.sanitizeText(cleanEmail.substringBefore("@"), 60)
            }
            if (company.isEmpty()) {
                invalid++
                continue
            }
            val district = if (emailIdx >= 2 && cols.getOrNull(1)?.isNotBlank() == true) {
                InputSanitizer.sanitizeText(cols[1], 60).ifEmpty { fallbackDistrict }
            } else {
                fallbackDistrict
            }
            if (!filterDistrict.isNullOrBlank() && !district.equals(filterDistrict, ignoreCase = true)) {
                continue
            }
            val industry = if (emailIdx >= 3 && cols.getOrNull(2)?.isNotBlank() == true) {
                InputSanitizer.sanitizeText(cols[2], 80).ifEmpty { "Manufacturing & Corporate" }
            } else {
                "Manufacturing & Corporate"
            }
            val role = if (emailIdx >= 4 && cols.getOrNull(3)?.isNotBlank() == true) {
                InputSanitizer.sanitizeText(cols[3], 80).ifEmpty { "HR & Finance" }
            } else {
                "HR & Finance"
            }
            val website = cols.getOrNull(emailIdx + 1)
                ?.let { InputSanitizer.sanitizeDisplayUrl(it) }
                .orEmpty()
            val phone = cols.getOrNull(emailIdx + 2)
                ?.let { InputSanitizer.sanitizePhone(it) }
                .orEmpty()
            val sourceUrl = cols.getOrNull(emailIdx + 3)
                ?.let { InputSanitizer.sanitizeDisplayUrl(it) }
                .orEmpty()

            seenHashes.add(hash)
            discoveredDistricts.add(district)
            parsedLeads.add(
                LeadEntity(
                    companyName = company,
                    districtName = district,
                    industry = industry,
                    contactRole = role,
                    email = cleanEmail,
                    emailHash = hash,
                    website = website,
                    sourceUrl = sourceUrl,
                    phone = phone,
                    status = LeadStatus.PENDING,
                    source = "CSV Import"
                )
            )
        }

        return CsvImportOutcome(
            newLeads = parsedLeads,
            newDistricts = discoveredDistricts.toList(),
            skippedDuplicates = skipped,
            invalidRows = invalid
        )
    }

    /**
     * Exports an AES-256-GCM encrypted backup payload (never containing bridge tokens/URLs).
     */
    fun exportEncryptedJsonBackup(payload: FullBackupPayload, passphrase: String): String {
        val plainJson = exportPlainJsonWithoutSecrets(payload)
        return KeystoreCryptoManager.encryptWithPassphrase(plainJson, passphrase)
    }

    fun exportPlainJsonWithoutSecrets(payload: FullBackupPayload): String {
        val root = JSONObject()
        root.put("version", 3)
        root.put("exportedAt", System.currentTimeMillis())

        val settingsObj = JSONObject()
            .put("activeDistrict", InputSanitizer.sanitizeText(payload.settings.activeDistrict, 60))
            .put("subjectMode", payload.settings.subjectMode.key)
            .put("delaySeconds", payload.settings.delaySeconds)
            .put("dailyCap", payload.settings.dailyCap)
            .put("sentTodayCount", payload.settings.sentTodayCount)
            .put("sentTodayDate", payload.settings.sentTodayDate)
            .put("subjectRotationCursor", payload.settings.subjectRotationCursor)
        root.put("settings", settingsObj)

        val districtsArr = JSONArray()
        payload.districts.forEach { d ->
            districtsArr.put(
                JSONObject()
                    .put("name", InputSanitizer.sanitizeText(d.name, 60))
                    .put("stateOrRegion", InputSanitizer.sanitizeText(d.stateOrRegion, 60))
                    .put("sortOrder", d.sortOrder)
                    .put("isCompleted", d.isCompleted)
                    .put("createdAt", d.createdAt)
            )
        }
        root.put("districts", districtsArr)

        val leadsArr = JSONArray()
        payload.leads.forEach { l ->
            leadsArr.put(
                JSONObject()
                    .put("companyName", l.companyName)
                    .put("districtName", l.districtName)
                    .put("industry", l.industry)
                    .put("contactRole", l.contactRole)
                    .put("email", l.email)
                    .put("website", l.website)
                    .put("sourceUrl", l.sourceUrl)
                    .put("phone", l.phone)
                    .put("status", l.status.name)
                    .put("subjectVariantUsed", l.subjectVariantUsed ?: JSONObject.NULL)
                    .put("lastEmailedAt", l.lastEmailedAt ?: JSONObject.NULL)
                    .put("lastReplySnippet", l.lastReplySnippet ?: JSONObject.NULL)
                    .put("lastRepliedAt", l.lastRepliedAt ?: JSONObject.NULL)
                    .put("source", l.source)
                    .put("createdAt", l.createdAt)
            )
        }
        root.put("leads", leadsArr)

        val logsArr = JSONArray()
        payload.outreachLogs.forEach { log ->
            logsArr.put(
                JSONObject()
                    .put("leadId", log.leadId)
                    .put("companyName", log.companyName)
                    .put("email", log.email)
                    .put("districtName", log.districtName)
                    .put("subjectUsed", log.subjectUsed)
                    .put("channel", log.channel)
                    .put("result", log.result)
                    .put("timestamp", log.timestamp)
            )
        }
        root.put("outreachLogs", logsArr)

        val repliesArr = JSONArray()
        payload.replyEvents.forEach { ev ->
            repliesArr.put(
                JSONObject()
                    .put("leadEmail", ev.leadEmail)
                    .put("companyName", ev.companyName)
                    .put("replyText", ev.replyText)
                    .put("detectedOptOut", ev.detectedOptOut)
                    .put("source", ev.source)
                    .put("timestamp", ev.timestamp)
            )
        }
        root.put("replyEvents", repliesArr)

        return root.toString(2)
    }

    fun parseBackupOrLeadsJson(
        rawInput: String,
        fallbackDistrict: String,
        passphrase: String? = null
    ): Result<FullBackupPayload> {
        return try {
            if (rawInput.length > InputSanitizer.MAX_IMPORT_BYTES) {
                return Result.failure(IllegalArgumentException("JSON payload exceeds 2 MB safety limit."))
            }
            var trimmed = rawInput.trim()
            if (trimmed.startsWith("{")) {
                val probe = JSONObject(trimmed)
                if (probe.optBoolean("encryptedBackup", false)) {
                    val pass = passphrase?.trim().orEmpty()
                    if (pass.isEmpty()) {
                        return Result.failure(IllegalArgumentException("Passphrase required to decrypt backup."))
                    }
                    trimmed = KeystoreCryptoManager.decryptWithPassphrase(probe, pass).getOrElse {
                        return Result.failure(it)
                    }
                }
            }

            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                val leads = parseLeadArray(arr, fallbackDistrict)
                return Result.success(
                    FullBackupPayload(
                        districts = emptyList(),
                        leads = leads,
                        outreachLogs = emptyList(),
                        replyEvents = emptyList(),
                        settings = OutreachSettings(activeDistrict = fallbackDistrict)
                    )
                )
            }

            val root = JSONObject(trimmed)
            val sObj = root.optJSONObject("settings")
            val settings = if (sObj != null) {
                OutreachSettings(
                    activeDistrict = InputSanitizer.sanitizeText(sObj.optString("activeDistrict", fallbackDistrict), 60)
                        .ifEmpty { fallbackDistrict },
                    subjectMode = SubjectSelectionMode.fromKey(sObj.optString("subjectMode", "ROTATE")),
                    delaySeconds = sObj.optInt("delaySeconds", 4).coerceIn(2, 30),
                    dailyCap = sObj.optInt("dailyCap", 40).coerceIn(5, 200),
                    sentTodayCount = sObj.optInt("sentTodayCount", 0).coerceAtLeast(0),
                    sentTodayDate = InputSanitizer.sanitizeText(
                        sObj.optString("sentTodayDate", OutreachSettings.todayDateKey()),
                        16
                    ),
                    subjectRotationCursor = sObj.optInt("subjectRotationCursor", 0).coerceAtLeast(0)
                )
            } else {
                OutreachSettings(activeDistrict = fallbackDistrict)
            }

            val districtsArr = root.optJSONArray("districts") ?: JSONArray()
            val districts = buildList {
                val limit = minOf(districtsArr.length(), InputSanitizer.MAX_IMPORT_ROWS)
                for (i in 0 until limit) {
                    val d = districtsArr.optJSONObject(i) ?: continue
                    val name = InputSanitizer.sanitizeText(d.optString("name"), 60)
                    if (name.isNotEmpty()) {
                        add(
                            DistrictEntity(
                                name = name,
                                stateOrRegion = InputSanitizer.sanitizeText(d.optString("stateOrRegion", "Pan-India"), 60),
                                sortOrder = d.optInt("sortOrder", i),
                                isCompleted = d.optBoolean("isCompleted", false),
                                createdAt = d.optLong("createdAt", System.currentTimeMillis())
                            )
                        )
                    }
                }
            }

            val leadsArr = root.optJSONArray("leads") ?: JSONArray()
            val leads = parseLeadArray(leadsArr, fallbackDistrict)

            val logsArr = root.optJSONArray("outreachLogs") ?: JSONArray()
            val logs = buildList {
                val limit = minOf(logsArr.length(), InputSanitizer.MAX_IMPORT_ROWS)
                for (i in 0 until limit) {
                    val o = logsArr.optJSONObject(i) ?: continue
                    val email = InputSanitizer.sanitizeEmail(o.optString("email")) ?: continue
                    add(
                        OutreachLogEntity(
                            leadId = o.optLong("leadId", 0L),
                            companyName = InputSanitizer.sanitizeText(o.optString("companyName"), 120),
                            email = email,
                            districtName = InputSanitizer.sanitizeText(o.optString("districtName"), 60),
                            subjectUsed = InputSanitizer.sanitizeText(o.optString("subjectUsed"), 200),
                            channel = InputSanitizer.sanitizeText(o.optString("channel"), 60),
                            result = InputSanitizer.sanitizeText(o.optString("result"), 120),
                            timestamp = o.optLong("timestamp", System.currentTimeMillis())
                        )
                    )
                }
            }

            val repliesArr = root.optJSONArray("replyEvents") ?: JSONArray()
            val replies = buildList {
                val limit = minOf(repliesArr.length(), InputSanitizer.MAX_IMPORT_ROWS)
                for (i in 0 until limit) {
                    val r = repliesArr.optJSONObject(i) ?: continue
                    val email = InputSanitizer.sanitizeEmail(r.optString("leadEmail")) ?: continue
                    add(
                        ReplyEventEntity(
                            leadEmail = email,
                            leadEmailHash = KeystoreCryptoManager.blindIndexEmail(email),
                            companyName = InputSanitizer.sanitizeText(r.optString("companyName"), 120),
                            replyText = InputSanitizer.sanitizeText(r.optString("replyText"), 280),
                            detectedOptOut = r.optBoolean("detectedOptOut", false),
                            source = InputSanitizer.sanitizeText(r.optString("source", "Backup"), 60),
                            timestamp = r.optLong("timestamp", System.currentTimeMillis())
                        )
                    )
                }
            }

            Result.success(
                FullBackupPayload(
                    districts = districts,
                    leads = leads,
                    outreachLogs = logs,
                    replyEvents = replies,
                    settings = settings
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseLeadArray(arr: JSONArray, fallbackDistrict: String): List<LeadEntity> {
        val seenHashes = mutableSetOf<String>()
        val limit = minOf(arr.length(), InputSanitizer.MAX_IMPORT_ROWS)
        return buildList {
            for (i in 0 until limit) {
                val o = arr.optJSONObject(i) ?: continue
                val cleanEmail = InputSanitizer.sanitizeEmail(o.optString("email")) ?: continue
                val hash = KeystoreCryptoManager.blindIndexEmail(cleanEmail)
                if (hash in seenHashes) continue
                seenHashes.add(hash)
                val company = InputSanitizer.sanitizeText(o.optString("companyName"), 120)
                    .ifEmpty { "Unknown Plant" }
                val district = InputSanitizer.sanitizeText(o.optString("districtName", fallbackDistrict), 60)
                    .ifEmpty { fallbackDistrict }
                add(
                    LeadEntity(
                        companyName = company,
                        districtName = district,
                        industry = InputSanitizer.sanitizeText(o.optString("industry", "Manufacturing"), 80),
                        contactRole = InputSanitizer.sanitizeText(o.optString("contactRole", "HR & Finance"), 80),
                        email = cleanEmail,
                        emailHash = hash,
                        website = InputSanitizer.sanitizeDisplayUrl(o.optString("website")),
                        sourceUrl = InputSanitizer.sanitizeDisplayUrl(o.optString("sourceUrl")),
                        phone = InputSanitizer.sanitizePhone(o.optString("phone")),
                        status = LeadStatus.fromString(InputSanitizer.sanitizeText(o.optString("status", "PENDING"), 24)),
                        subjectVariantUsed = o.optString("subjectVariantUsed")
                            .takeIf { it.isNotBlank() && it != "null" }
                            ?.let { InputSanitizer.sanitizeText(it, 32) },
                        lastEmailedAt = if (o.isNull("lastEmailedAt")) null else o.optLong("lastEmailedAt"),
                        lastReplySnippet = o.optString("lastReplySnippet")
                            .takeIf { it.isNotBlank() && it != "null" }
                            ?.let { InputSanitizer.sanitizeText(it, 240) },
                        lastRepliedAt = if (o.isNull("lastRepliedAt")) null else o.optLong("lastRepliedAt"),
                        source = InputSanitizer.sanitizeText(o.optString("source", "JSON Import"), 60),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun csvEscape(value: String): String {
        val safe = InputSanitizer.neutralizeCsvFormulaCell(value)
        return if (safe.contains(',') || safe.contains('"')) {
            "\"" + safe.replace("\"", "\"\"") + "\""
        } else {
            safe
        }
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                (ch == ',' || ch == '\t') && !inQuotes -> {
                    result.add(current.toString().trim())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString().trim())
        return result
    }
}
