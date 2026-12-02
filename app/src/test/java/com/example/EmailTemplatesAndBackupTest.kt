package com.example

import com.example.data.backup.BackupExportManager
import com.example.data.leads.RealLeadIngestionRepository
import com.example.domain.EmailTemplates
import com.example.domain.SubjectVariant
import com.example.security.InputSanitizer
import com.example.security.KeystoreCryptoManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailTemplatesAndBackupTest {

    @Test
    fun emailTemplateSubstitutesCompanyAndMatchesSignature() {
        val company = "Bharat Precision Works"
        assertEquals(
            "Bharat Precision Works – free WC, GMC & Fire policy audit?",
            EmailTemplates.renderSubject(company, SubjectVariant.DEFAULT)
        )
        assertEquals(
            "Second opinion on Bharat Precision Works's insurance renewal",
            EmailTemplates.renderSubject(company, SubjectVariant.ALT_1)
        )
        assertEquals(
            "Are Bharat Precision Works's plant workers fully covered?",
            EmailTemplates.renderSubject(company, SubjectVariant.ALT_2)
        )

        val body = EmailTemplates.renderBody(company)
        assertTrue(body.contains("Hi Bharat Precision Works team,"))
        assertTrue(body.contains("Reply 'No' if not relevant and I won't follow up."))
        assertTrue(body.contains("Harshit Bhardwaj"))
        assertTrue(body.contains("+91-9518842774"))
        assertTrue(body.contains("https://teamwork-website.vercel.app/"))
    }

    @Test
    fun optOutDetectionCatchesNoRepliesOnly() {
        assertTrue(EmailTemplates.isOptOutReply("No"))
        assertTrue(EmailTemplates.isOptOutReply("No thanks, not interested."))
        assertFalse(EmailTemplates.isOptOutReply("Yes, please share WC quotes on Thursday."))
    }

    @Test
    fun inputSanitizerBlocksXssFormulaInjectionAndHeaderInjection() {
        val xss = InputSanitizer.sanitizeText("<script>alert(1)</script>Acme <b>Plant</b>")
        assertFalse(xss.contains("<script>"))
        assertEquals("alert(1)Acme Plant", xss)

        val formula = InputSanitizer.sanitizeText("=CMD|'/C calc'!A0")
        assertFalse(formula.startsWith("="))

        val exportedCell = InputSanitizer.neutralizeCsvFormulaCell("=HYPERLINK(\"http://evil.com\")")
        assertTrue(exportedCell.startsWith("'="))

        assertNull(InputSanitizer.sanitizeEmail("hr@company.in\r\nBcc: attacker@evil.com"))
        assertNull(InputSanitizer.sanitizeEmail("not-an-email"))
        assertEquals("hr@company.in", InputSanitizer.sanitizeEmail("  HR@Company.IN "))

        assertEquals("", InputSanitizer.sanitizeDisplayUrl("javascript:alert(1)"))
        assertEquals("", InputSanitizer.sanitizeDisplayUrl("http://127.0.0.1/admin"))
        assertEquals("https://bharatprecision.in/contact", InputSanitizer.sanitizeDisplayUrl("https://bharatprecision.in/contact"))
        assertEquals("+91-9811022334", InputSanitizer.sanitizePhone("+91-9811022334"))
        assertEquals("", InputSanitizer.sanitizePhone("123"))
    }

    @Test
    fun networkUrlValidatorBlocksCleartextAndUntrustedHosts() {
        assertTrue(InputSanitizer.validateBridgeUrl("http://script.google.com/macros/s/abc/exec").isFailure)
        assertTrue(InputSanitizer.validateBridgeUrl("https://127.0.0.1/exec").isFailure)
        assertTrue(InputSanitizer.validateBridgeUrl("https://evil-webhook.com/exec").isFailure)
        assertTrue(InputSanitizer.validateBridgeUrl("https://script.google.com/macros/s/abc123/exec").isSuccess)
        assertTrue(InputSanitizer.validateSheetSyncUrl("https://docs.google.com/spreadsheets/d/abc/export?format=csv").isSuccess)
    }

    @Test
    fun csvImporterDeduplicatesAndFiltersInvalidRows() {
        val existingHash = KeystoreCryptoManager.blindIndexEmail("existing@plant.in")
        val csv = """
            Company Name,District,Industry,Contact Role,Email,Website,Phone
            Existing Plant,Gurugram,Steel,HR,existing@plant.in,https://existing.in,+91-9811100000
            =CMD|calc,Gurugram,Auto,HR,invalid-email,,
            <img src=x>Verified Plant,Pune,Pharma,Finance,finance@verifiedplant.in,https://verifiedplant.in,+91-9822233344
        """.trimIndent()
        val outcome = BackupExportManager.parseLeadsFromCsv(csv, "Gurugram", setOf(existingHash))
        assertEquals(1, outcome.newLeads.size)
        assertEquals(1, outcome.skippedDuplicates)
        assertEquals(1, outcome.invalidRows)
        val lead = outcome.newLeads.first()
        assertEquals("Verified Plant", lead.companyName)
        assertEquals("finance@verifiedplant.in", lead.email)
        assertEquals("https://verifiedplant.in", lead.website)
        assertEquals("+91-9822233344", lead.phone)
    }

    @Test
    fun snippetExtractorParsesCompanyWebsiteSourcePhoneAndDeduplicates() {
        val existingHash = KeystoreCryptoManager.blindIndexEmail("dup@manesarplant.in")
        val snippet = """
            Bharat Precision Auto Ltd | Sector 18 Gurugram
            https://bharatprecision.in/contact-us
            hr@bharatprecision.in  +91-9811022334
            Duplicate Unit - dup@manesarplant.in
            Shakti Packaging Works - info@shaktipackaging.com
        """.trimIndent()

        val outcome = RealLeadIngestionRepository.extractLeadsFromSnippetOrUrls(
            rawText = snippet,
            activeDistrict = "Gurugram",
            existingEmailHashes = setOf(existingHash)
        )
        assertEquals(2, outcome.leads.size)
        assertEquals(1, outcome.skippedDuplicates)

        val first = outcome.leads[0]
        assertEquals("Bharat Precision Auto Ltd", first.companyName)
        assertEquals("hr@bharatprecision.in", first.email)
        assertEquals("https://bharatprecision.in", first.website)
        assertEquals("https://bharatprecision.in/contact-us", first.sourceUrl)
        assertEquals("+91-9811022334", first.phone)
        assertEquals("Auto & Precision Manufacturing", first.industry)
        assertEquals("HR & Admin", first.contactRole)

        val second = outcome.leads[1]
        assertEquals("Shakti Packaging Works", second.companyName)
        assertEquals("https://shaktipackaging.com", second.website)
        assertEquals("Packaging & Polymers", second.industry)
    }

    @Test
    fun appsScriptBridgeIncludesUnifiedSearchAndConstantTimeAuth() {
        assertTrue(EmailTemplates.APPS_SCRIPT_CODE.contains("action === \"searchLeads\""))
        assertTrue(EmailTemplates.APPS_SCRIPT_CODE.contains("discoverDistrictLeads"))
        assertTrue(EmailTemplates.APPS_SCRIPT_CODE.contains("constantTimeEquals"))
        assertTrue(EmailTemplates.APPS_SCRIPT_CODE.contains("BRIDGE_SECRET_TOKEN"))
    }
}
