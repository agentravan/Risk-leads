package com.example.domain

object BusinessIdentity {
    const val ADVISOR_NAME = "Harshit Bhardwaj"
    const val ADVISOR_TITLE = "Corporate Insurance & Risk Advisor"
    const val PHONE_WHATSAPP = "+91-9518842774"
    const val PHONE_DIAL = "+919518842774"
    const val WEBSITE = "https://teamwork-website.vercel.app/"
    val CORE_PRODUCTS = listOf(
        "Workmen Compensation (WC)",
        "Group Medical Cover (GMC)",
        "Fire & Safety / Property Insurance",
        "Factory & Corporate Insurance"
    )
}

enum class SubjectVariant(
    val key: String,
    val label: String,
    val template: String
) {
    DEFAULT(
        key = "DEFAULT",
        label = "Default",
        template = "{{Company Name}} – free WC, GMC & Fire policy audit?"
    ),
    ALT_1(
        key = "ALT_1",
        label = "Alt 1",
        template = "Second opinion on {{Company Name}}'s insurance renewal"
    ),
    ALT_2(
        key = "ALT_2",
        label = "Alt 2",
        template = "Are {{Company Name}}'s plant workers fully covered?"
    );

    fun render(companyName: String): String =
        template.replace("{{Company Name}}", companyName.trim())
}

enum class SubjectSelectionMode(val key: String, val label: String) {
    ROTATE("ROTATE", "Rotate (Auto)"),
    DEFAULT("DEFAULT", "Default"),
    ALT_1("ALT_1", "Alt 1"),
    ALT_2("ALT_2", "Alt 2");

    companion object {
        fun fromKey(key: String): SubjectSelectionMode =
            entries.firstOrNull { it.key == key } ?: ROTATE
    }
}

object EmailTemplates {
    const val BODY_TEMPLATE =
        """Hi {{Company Name}} team,

Most plants in NCR and Punjab renew Workmen Compensation, Group Medical and Fire policies on autopilot – and often overpay or carry gaps (wrong wage declarations, under-insured stock/machinery, missing contract-labour cover).

I'd like to offer {{Company Name}} a free, no-obligation policy audit:
• Gap check on your current WC, GMC and Fire/Property policies
• Side-by-side quotes from multiple insurers before your next renewal
• A one-page summary you can share with HR and Finance

All I need is your current policy schedules (or just renewal dates).

Would a quick 10-minute call or WhatsApp this week work?

Reply 'No' if not relevant and I won't follow up.

Best Regards,
Harshit Bhardwaj
Corporate Insurance & Risk Advisor
Phone/WhatsApp: +91-9518842774
Website: https://teamwork-website.vercel.app/"""

    fun renderSubject(companyName: String, variant: SubjectVariant): String =
        variant.render(companyName)

    fun renderBody(companyName: String): String =
        BODY_TEMPLATE.replace("{{Company Name}}", companyName.trim())

    fun selectVariant(mode: SubjectSelectionMode, rotationIndex: Int): SubjectVariant {
        return when (mode) {
            SubjectSelectionMode.ROTATE -> {
                val all = SubjectVariant.entries
                all[rotationIndex.mod(all.size)]
            }
            SubjectSelectionMode.DEFAULT -> SubjectVariant.DEFAULT
            SubjectSelectionMode.ALT_1 -> SubjectVariant.ALT_1
            SubjectSelectionMode.ALT_2 -> SubjectVariant.ALT_2
        }
    }

    fun isOptOutReply(replyText: String): Boolean {
        val normalized = replyText.trim().lowercase()
        if (normalized.isEmpty()) return false
        val optOutRegex = Regex("""\b(no|nope|not interested|unsubscribe|stop|remove|opt out|opt-out|do not contact|dont contact|don't contact)\b""")
        return optOutRegex.containsMatchIn(normalized)
    }

    const val APPS_SCRIPT_CODE = """/**
 * RiskPulse Unified Search + Google Sheets + Gmail Bridge
 * Setup once in script.google.com:
 *   Project Settings -> Script Properties:
 *     BRIDGE_SECRET_TOKEN = <paste token generated in RiskPulse app>
 *     LEAD_SHEET_ID       = <optional Google Sheet ID>
 * Deploy -> New deployment -> Web app -> Execute as: Me | Access: Anyone
 */
function doPost(e) {
  try {
    var payload = JSON.parse((e && e.postData && e.postData.contents) || "{}");
    var props = PropertiesService.getScriptProperties();
    var expectedToken = props.getProperty("BRIDGE_SECRET_TOKEN") || "";
    var providedToken = String(payload.bearerToken || "");

    if (!expectedToken || !constantTimeEquals(expectedToken, providedToken)) {
      return jsonOut({ ok: false, error: "Unauthorized: Invalid or missing bearer token" });
    }

    var action = payload.action || "ping";

    if (action === "ping") {
      return jsonOut({ ok: true, account: Session.getActiveUser().getEmail() });
    }

    if (action === "searchLeads") {
      var district = String(payload.district || "").trim();
      if (!district) return jsonOut({ ok: false, error: "District is required" });
      var category = String(payload.industry || "manufacturing factory industrial warehouse corporate").trim();
      var leads = discoverDistrictLeads(district, category);
      return jsonOut({ ok: true, leads: leads, query: district + " " + category });
    }

    if (action === "fetchLeads") {
      var targetDistrict = String(payload.district || "").trim().toLowerCase();
      var sheetId = props.getProperty("LEAD_SHEET_ID");
      var ss = sheetId ? SpreadsheetApp.openById(sheetId) : SpreadsheetApp.getActiveSpreadsheet();
      if (!ss) return jsonOut({ ok: false, error: "No Google Sheet bound or LEAD_SHEET_ID set" });
      var sheet = ss.getSheets()[0];
      var rows = sheet.getDataRange().getValues();
      var leads = [];
      for (var r = 1; r < rows.length; r++) {
        var row = rows[r];
        var company = String(row[0] || "").trim();
        var dist = String(row[1] || "").trim();
        var industry = String(row[2] || "").trim();
        var role = String(row[3] || "").trim();
        var email = String(row[4] || "").trim().toLowerCase();
        var website = String(row[5] || "").trim();
        var phone = String(row[6] || "").trim();
        if (!company || !email || email.indexOf("@") === -1) continue;
        if (targetDistrict && dist.toLowerCase() !== targetDistrict) continue;
        leads.push({
          companyName: company,
          districtName: dist,
          industry: industry,
          contactRole: role,
          email: email,
          website: website,
          sourceUrl: ss.getUrl(),
          phone: phone
        });
      }
      return jsonOut({ ok: true, leads: leads });
    }

    if (action === "send") {
      var to = String(payload.to || "").trim();
      var subject = String(payload.subject || "").trim();
      var body = String(payload.body || "");
      if (!to || !subject || !body) {
        return jsonOut({ ok: false, error: "Missing to, subject, or body" });
      }
      GmailApp.sendEmail(to, subject, body, { name: "Harshit Bhardwaj" });
      return jsonOut({ ok: true, sentTo: to, sentAt: new Date().toISOString() });
    }

    if (action === "checkReplies") {
      var emails = payload.emails || [];
      var replies = [];
      var threads = GmailApp.search("in:inbox newer_than:14d", 0, 50);
      for (var i = 0; i < threads.length; i++) {
        var msgs = threads[i].getMessages();
        var last = msgs[msgs.length - 1];
        var from = (last.getFrom() || "").toLowerCase();
        for (var j = 0; j < emails.length; j++) {
          var target = String(emails[j]).toLowerCase();
          if (from.indexOf(target) !== -1) {
            replies.push({
              email: target,
              snippet: last.getPlainBody().slice(0, 280),
              receivedAt: last.getDate().getTime()
            });
            break;
          }
        }
      }
      return jsonOut({ ok: true, replies: replies });
    }

    return jsonOut({ ok: false, error: "Unknown action: " + action });
  } catch (err) {
    return jsonOut({ ok: false, error: String(err) });
  }
}

function discoverDistrictLeads(district, category) {
  var q = encodeURIComponent(district + " " + category + " contact email");
  var searchUrl = "https://html.duckduckgo.com/html/?q=" + q;
  var resp = UrlFetchApp.fetch(searchUrl, {
    muteHttpExceptions: true,
    followRedirects: true,
    headers: { "User-Agent": "Mozilla/5.0 (compatible; RiskPulseBot/1.0)" }
  });
  var html = resp.getContentText() || "";
  var results = [];
  var seenEmails = {};
  var linkRegex = /<a[^>]+class="result__a"[^>]+href="([^"]+)"[^>]*>([\s\S]*?)<\/a>/gi;
  var match;
  var count = 0;

  while ((match = linkRegex.exec(html)) !== null && count < 10) {
    count++;
    var rawHref = match[1];
    var title = match[2].replace(/<[^>]+>/g, "").trim();
    var targetUrl = decodeDdgUrl(rawHref);
    if (!targetUrl || targetUrl.indexOf("http") !== 0) continue;

    var siteResp = safeFetch(targetUrl);
    if (!siteResp) continue;
    var emails = extractEmails(siteResp);
    if (emails.length === 0) {
      var contactResp = safeFetch(targetUrl.replace(/\/$/, "") + "/contact");
      if (contactResp) emails = extractEmails(contactResp);
    }
    if (emails.length === 0) continue;

    var email = emails[0];
    if (seenEmails[email]) continue;
    seenEmails[email] = true;

    var phones = extractPhones(siteResp);
    var domainHost = targetUrl.replace(/^https?:\/\/(www\.)?/, "").split("/")[0];
    results.push({
      companyName: (title.split("|")[0].split("-")[0] || domainHost).trim().slice(0, 100),
      districtName: district,
      industry: "Industrial / Corporate",
      contactRole: "HR / Admin / Risk",
      email: email,
      website: "https://" + domainHost,
      sourceUrl: targetUrl,
      phone: phones.length > 0 ? phones[0] : ""
    });
  }
  return results;
}

function safeFetch(url) {
  try {
    var r = UrlFetchApp.fetch(url, {
      muteHttpExceptions: true,
      followRedirects: true,
      validateHttpsCertificates: true,
      headers: { "User-Agent": "Mozilla/5.0" }
    });
    if (r.getResponseCode() >= 200 && r.getResponseCode() < 300) {
      return (r.getContentText() || "").slice(0, 120000);
    }
  } catch (e) {}
  return "";
}

function decodeDdgUrl(href) {
  var m = /uddg=([^&]+)/.exec(href);
  if (m) return decodeURIComponent(m[1]);
  return href;
}

function extractEmails(text) {
  var matches = text.match(/[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,10}/g) || [];
  var out = [];
  for (var i = 0; i < matches.length; i++) {
    var e = matches[i].toLowerCase();
    if (e.indexOf(".png") !== -1 || e.indexOf(".jpg") !== -1 || e.indexOf("example.com") !== -1) continue;
    if (out.indexOf(e) === -1) out.push(e);
  }
  return out;
}

function extractPhones(text) {
  var matches = text.match(/(?:\+91[\s-]?)?[6-9]\d{9}/g) || [];
  return matches.slice(0, 2);
}

function constantTimeEquals(a, b) {
  if (a.length !== b.length) return false;
  var diff = 0;
  for (var i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

function jsonOut(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}"""
}
