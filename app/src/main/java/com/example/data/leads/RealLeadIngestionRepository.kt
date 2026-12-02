package com.example.data.leads

import com.example.data.backup.BackupExportManager
import com.example.data.db.LeadEntity
import com.example.data.db.LeadStatus
import com.example.data.network.AppsScriptBridgeClient
import com.example.security.InputSanitizer
import com.example.security.KeystoreCryptoManager

data class SheetSyncOutcome(
    val leads: List<LeadEntity>,
    val skippedDuplicates: Int,
    val invalidRows: Int,
    val sourceLabel: String
)

/**
 * Real lead ingestion repository replacing any hardcoded sample generator.
 * Supports:
 * 1. Automatic District-by-District Lead Discovery via Apps Script Search Bridge
 * 2. Direct Google Sheets / Apps Script live sync (HTTPS + Bearer token or Sheet CSV export URL)
 * 3. Smart Snippet / URL Extractor fallback for offline or rate-limited search sessions
 * 4. Verified CSV/Excel bulk import & quick manual sales-rep field entry
 */
class RealLeadIngestionRepository(
    private val bridgeClient: AppsScriptBridgeClient
) {
    suspend fun discoverLeadsViaBridge(
        district: String,
        appsScriptUrl: String,
        bearerToken: String,
        existingEmailHashes: Set<String>
    ): Result<SheetSyncOutcome> {
        if (appsScriptUrl.isBlank() || bearerToken.isBlank()) {
            return Result.failure(
                IllegalStateException("Apps Script Search Bridge is not configured yet.")
            )
        }
        val res = bridgeClient.searchDistrictLeads(
            webhookUrl = appsScriptUrl,
            bearerToken = bearerToken,
            district = district
        )
        if (!res.ok) {
            return Result.failure(
                IllegalStateException(res.error ?: "Live district search unavailable right now.")
            )
        }
        val seen = existingEmailHashes.toMutableSet()
        val discovered = mutableListOf<LeadEntity>()
        var skipped = 0
        for (row in res.rows) {
            val hash = KeystoreCryptoManager.blindIndexEmail(row.email)
            if (hash in seen) {
                skipped++
                continue
            }
            seen.add(hash)
            discovered.add(
                LeadEntity(
                    companyName = row.companyName,
                    districtName = row.districtName,
                    industry = row.industry,
                    contactRole = row.contactRole,
                    email = row.email,
                    emailHash = hash,
                    website = row.website,
                    sourceUrl = row.sourceUrl,
                    phone = row.phone,
                    status = LeadStatus.PENDING,
                    source = "Apps Script Search"
                )
            )
        }
        return Result.success(
            SheetSyncOutcome(
                leads = discovered,
                skippedDuplicates = skipped,
                invalidRows = 0,
                sourceLabel = "Apps Script Search Bridge"
            )
        )
    }

    suspend fun syncLeadsFromGoogleSheet(
        district: String,
        appsScriptUrl: String,
        bearerToken: String,
        sheetCsvUrl: String,
        existingEmailHashes: Set<String>
    ): Result<SheetSyncOutcome> {
        // Prefer authenticated Apps Script Sheet endpoint when configured
        if (appsScriptUrl.isNotBlank() && bearerToken.isNotBlank()) {
            val res = bridgeClient.fetchLeadsFromBridge(appsScriptUrl, bearerToken, district)
            if (res.ok) {
                val seen = existingEmailHashes.toMutableSet()
                val imported = mutableListOf<LeadEntity>()
                var skipped = 0
                for (row in res.rows) {
                    val hash = KeystoreCryptoManager.blindIndexEmail(row.email)
                    if (hash in seen) {
                        skipped++
                        continue
                    }
                    seen.add(hash)
                    imported.add(
                        LeadEntity(
                            companyName = row.companyName,
                            districtName = row.districtName,
                            industry = row.industry,
                            contactRole = row.contactRole,
                            email = row.email,
                            emailHash = hash,
                            website = row.website,
                            sourceUrl = row.sourceUrl,
                            phone = row.phone,
                            status = LeadStatus.PENDING,
                            source = "Google Sheet Bridge"
                        )
                    )
                }
                return Result.success(
                    SheetSyncOutcome(
                        leads = imported,
                        skippedDuplicates = skipped,
                        invalidRows = 0,
                        sourceLabel = "Google Sheet (Apps Script)"
                    )
                )
            }
            if (sheetCsvUrl.isBlank()) {
                return Result.failure(IllegalStateException(res.error ?: "Google Sheet bridge sync failed."))
            }
        }

        // Fallback to direct HTTPS Google Sheet CSV export URL
        if (sheetCsvUrl.isNotBlank()) {
            val csvRes = bridgeClient.fetchPublishedSheetCsv(sheetCsvUrl)
            return csvRes.map { csvText ->
                val parsed = BackupExportManager.parseLeadsFromCsv(
                    csvText = csvText,
                    fallbackDistrict = district,
                    existingEmailHashes = existingEmailHashes,
                    filterDistrict = district
                )
                SheetSyncOutcome(
                    leads = parsed.newLeads.map { it.copy(source = "Google Sheet CSV") },
                    skippedDuplicates = parsed.skippedDuplicates,
                    invalidRows = parsed.invalidRows,
                    sourceLabel = "Google Sheet CSV"
                )
            }
        }

        return Result.failure(
            IllegalStateException("Configure a Google Sheet CSV URL or Apps Script Bridge in Settings first.")
        )
    }

    fun buildValidatedManualLead(
        companyName: String,
        districtName: String,
        industry: String,
        contactRole: String,
        email: String,
        website: String = "",
        phone: String = "",
        existingEmailHashes: Set<String>
    ): Result<LeadEntity> {
        val cleanCompany = InputSanitizer.sanitizeText(companyName, 120)
        val cleanEmail = InputSanitizer.sanitizeEmail(email)
            ?: return Result.failure(IllegalArgumentException("Enter a valid corporate email address."))
        if (cleanCompany.isEmpty()) {
            return Result.failure(IllegalArgumentException("Company name is required."))
        }
        val hash = KeystoreCryptoManager.blindIndexEmail(cleanEmail)
        if (hash in existingEmailHashes) {
            return Result.failure(IllegalArgumentException("Duplicate email blocked: $cleanEmail already exists."))
        }
        val cleanDistrict = InputSanitizer.sanitizeText(districtName, 60).ifEmpty { "Gurugram" }
        val cleanIndustry = InputSanitizer.sanitizeText(industry, 80).ifEmpty { "Manufacturing & Corporate" }
        val cleanRole = InputSanitizer.sanitizeText(contactRole, 80).ifEmpty { "HR & Finance" }
        val cleanWebsite = InputSanitizer.sanitizeDisplayUrl(website)
        val cleanPhone = InputSanitizer.sanitizePhone(phone)

        return Result.success(
            LeadEntity(
                companyName = cleanCompany,
                districtName = cleanDistrict,
                industry = cleanIndustry,
                contactRole = cleanRole,
                email = cleanEmail,
                emailHash = hash,
                website = cleanWebsite,
                sourceUrl = "",
                phone = cleanPhone,
                status = LeadStatus.PENDING,
                source = "Manual Field Entry"
            )
        )
    }

    companion object {
        private val INLINE_EMAIL_REGEX = Regex("[a-zA-Z0-9._%+-]{1,64}@[a-zA-Z0-9.-]{1,189}\\.[a-zA-Z]{2,12}")
        private val INLINE_URL_REGEX = Regex("https?://[^\\s<>\"')\\]]+", RegexOption.IGNORE_CASE)
        private val INLINE_PHONE_REGEX = Regex("(?:\\+91[\\s-]?)?[6-9]\\d{9}|0\\d{2,4}[\\s-]?\\d{6,8}")
        private val FREE_MAIL_DOMAINS = setOf(
            "gmail.com", "yahoo.com", "yahoo.co.in", "outlook.com",
            "hotmail.com", "rediffmail.com", "live.com", "icloud.com", "example.com"
        )
        private val BLOCKED_EMAIL_SUFFIXES = listOf(".png", ".jpg", ".jpeg", ".webp", ".svg", ".gif")

        /**
         * Extracts sanitized, deduplicated corporate leads from pasted Google Search/Maps snippets,
         * directory listings, or contact blocks when live external search is offline or unconfigured.
         */
        fun extractLeadsFromSnippetOrUrls(
            rawText: String,
            activeDistrict: String,
            existingEmailHashes: Set<String>
        ): SheetSyncOutcome {
            if (rawText.length > InputSanitizer.MAX_IMPORT_BYTES) {
                return SheetSyncOutcome(emptyList(), 0, 1, "Snippet Extractor")
            }
            val cleanDistrict = InputSanitizer.sanitizeText(activeDistrict, 60).ifEmpty { "Gurugram" }
            val lines = rawText.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(InputSanitizer.MAX_IMPORT_ROWS)
                .toList()

            if (lines.isEmpty()) {
                return SheetSyncOutcome(emptyList(), 0, 0, "Snippet Extractor")
            }

            val seen = existingEmailHashes.toMutableSet()
            val extracted = mutableListOf<LeadEntity>()
            var skipped = 0
            var invalid = 0

            for (i in lines.indices) {
                val line = lines[i]
                val emailMatches = INLINE_EMAIL_REGEX.findAll(line).toList()
                if (emailMatches.isEmpty()) {
                    if (line.contains("@")) invalid++
                    continue
                }

                val windowStart = maxOf(0, i - 2)
                val windowEnd = minOf(lines.lastIndex, i + 1)
                val contextLines = lines.subList(windowStart, windowEnd + 1)
                val contextBlock = contextLines.joinToString("\n")

                val rawSourceUrl = INLINE_URL_REGEX.find(contextBlock)?.value.orEmpty()
                val sourceUrl = InputSanitizer.sanitizeDisplayUrl(rawSourceUrl)
                val phone = INLINE_PHONE_REGEX.find(contextBlock)?.value
                    ?.let { InputSanitizer.sanitizePhone(it) }
                    .orEmpty()

                for (match in emailMatches) {
                    val candidate = match.value.lowercase()
                    if (BLOCKED_EMAIL_SUFFIXES.any { candidate.endsWith(it) } ||
                        candidate.endsWith("@example.com")
                    ) {
                        invalid++
                        continue
                    }
                    val cleanEmail = InputSanitizer.sanitizeEmail(candidate)
                    if (cleanEmail == null) {
                        invalid++
                        continue
                    }
                    val hash = KeystoreCryptoManager.blindIndexEmail(cleanEmail)
                    if (hash in seen) {
                        skipped++
                        continue
                    }
                    seen.add(hash)

                    val domain = cleanEmail.substringAfter("@")
                    val derivedWebsite = when {
                        sourceUrl.isNotEmpty() -> extractRootWebsite(sourceUrl)
                        domain !in FREE_MAIL_DOMAINS -> InputSanitizer.sanitizeDisplayUrl("https://$domain")
                        else -> ""
                    }
                    val company = inferCompanyName(contextLines, i - windowStart, cleanEmail, domain)
                    val industry = inferIndustry(contextBlock)
                    val role = inferRoleFromEmail(cleanEmail)

                    extracted.add(
                        LeadEntity(
                            companyName = company,
                            districtName = cleanDistrict,
                            industry = industry,
                            contactRole = role,
                            email = cleanEmail,
                            emailHash = hash,
                            website = derivedWebsite,
                            sourceUrl = sourceUrl,
                            phone = phone,
                            status = LeadStatus.PENDING,
                            source = "Snippet / URL Extractor"
                        )
                    )
                }
            }

            return SheetSyncOutcome(
                leads = extracted,
                skippedDuplicates = skipped,
                invalidRows = invalid,
                sourceLabel = "Snippet / URL Extractor"
            )
        }

        private fun extractRootWebsite(url: String): String {
            return try {
                val uri = java.net.URI(url)
                val host = uri.host ?: return ""
                InputSanitizer.sanitizeDisplayUrl("https://$host")
            } catch (_: Exception) {
                ""
            }
        }

        private fun inferCompanyName(
            contextLines: List<String>,
            emailLineIdx: Int,
            email: String,
            domain: String
        ): String {
            for (idx in emailLineIdx downTo 0) {
                val stripped = contextLines[idx]
                    .replace(INLINE_EMAIL_REGEX, "")
                    .replace(INLINE_URL_REGEX, "")
                    .replace(INLINE_PHONE_REGEX, "")
                    .split("|", "—", "–", "•", " - ")
                    .firstOrNull()
                    ?.trim()
                    .orEmpty()
                val clean = InputSanitizer.sanitizeText(stripped, 90)
                    .trim(',', ':', ';', '-', '•')
                if (clean.length >= 3 && clean.any { it.isLetter() } &&
                    !clean.equals("email", ignoreCase = true) &&
                    !clean.equals("contact", ignoreCase = true) &&
                    !clean.equals("website", ignoreCase = true)
                ) {
                    return clean
                }
            }
            val label = if (domain !in FREE_MAIL_DOMAINS) {
                domain.substringBefore(".")
            } else {
                email.substringBefore("@")
            }
            val formatted = label.replace(Regex("[._-]+"), " ")
                .trim()
                .split(" ")
                .filter { it.isNotEmpty() }
                .joinToString(" ") { part ->
                    part.replaceFirstChar { ch -> ch.uppercaseChar() }
                }
            return InputSanitizer.sanitizeText(formatted, 80).ifEmpty { "Industrial Unit" }
        }

        private fun inferIndustry(text: String): String {
            val lower = text.lowercase()
            return when {
                "auto" in lower || "forging" in lower || "stamping" in lower -> "Auto & Precision Manufacturing"
                "pharma" in lower || "chemical" in lower -> "Pharma & Chemicals"
                "steel" in lower || "metal" in lower || "foundry" in lower -> "Metals & Engineering"
                "textile" in lower || "garment" in lower || "apparel" in lower -> "Textiles & Apparel"
                "warehouse" in lower || "logistics" in lower || "cold chain" in lower -> "Warehousing & Logistics"
                "packaging" in lower || "plastic" in lower || "polymer" in lower -> "Packaging & Polymers"
                "food" in lower || "agro" in lower -> "Food & Agro Processing"
                else -> "Industrial / Corporate"
            }
        }

        private fun inferRoleFromEmail(email: String): String {
            val local = email.substringBefore("@").lowercase()
            return when {
                "hr" in local || "people" in local || "talent" in local -> "HR & Admin"
                "safety" in local || "ehs" in local -> "EHS / Plant Safety"
                "finance" in local || "accounts" in local || "cfo" in local -> "Finance & Risk"
                "plant" in local || "factory" in local || "ops" in local -> "Plant Operations"
                else -> "HR / Admin / Risk"
            }
        }
    }
}
