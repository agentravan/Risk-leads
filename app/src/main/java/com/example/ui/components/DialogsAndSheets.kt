package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.db.LeadEntity
import com.example.domain.EmailTemplates
import com.example.domain.SubjectVariant
import com.example.ui.theme.JetBrainsMonoFamily
import java.security.SecureRandom

private fun generateStrongToken(): String {
    val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
    val rng = SecureRandom()
    return (1..28).map { chars[rng.nextInt(chars.length)] }.joinToString("")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupGuideSheet(
    currentBridgeUrl: String,
    currentBearerToken: String,
    currentSheetUrl: String,
    isTesting: Boolean,
    bridgeStatusMessage: String?,
    onGenerateAndStageToken: () -> String,
    onSaveCredentials: (bridgeUrl: String, bearerToken: String, sheetUrl: String) -> Unit,
    onTestBridge: (bridgeUrl: String, bearerToken: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var bridgeUrlInput by remember(currentBridgeUrl) { mutableStateOf(currentBridgeUrl) }
    var bearerTokenInput by remember(currentBearerToken) { mutableStateOf(currentBearerToken) }
    var sheetUrlInput by remember(currentSheetUrl) { mutableStateOf(currentSheetUrl) }
    var showToken by remember { mutableStateOf(false) }
    var showScriptCode by remember { mutableStateOf(false) }
    var copiedScriptBanner by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Apps Script Search, Sheets & Gmail Bridge",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "1-click Google ecosystem bridge for auto district lead search, Sheet sync, Gmail sending & reply checks. Stored in Keystore AES-256-GCM.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close setup guide")
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val steps = listOf(
                "1. Tap 'Generate & Copy Search + Mailer Script' below — it creates a secret Bearer Token and copies the full Code.gs script.",
                "2. Open script.google.com -> New Project -> paste into Code.gs.",
                "3. Project Settings -> Script Properties -> add BRIDGE_SECRET_TOKEN = <token shown below> (plus optional LEAD_SHEET_ID).",
                "4. Deploy -> New deployment -> Web app -> Execute as: Me | Who has access: Anyone -> paste Web App URL below & Save."
            )
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    steps.forEach { step ->
                        Text(
                            text = step,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = {
                    val token = if (bearerTokenInput.trim().length >= 12) {
                        bearerTokenInput.trim()
                    } else {
                        onGenerateAndStageToken()
                    }
                    bearerTokenInput = token
                    copyToClipboard(context, "Search + Mailer Apps Script", EmailTemplates.APPS_SCRIPT_CODE)
                    copiedScriptBanner = true
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("generate_copy_script_button")
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Generate & Copy Search + Mailer Script")
            }

            if (copiedScriptBanner && bearerTokenInput.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Script copied! Set BRIDGE_SECRET_TOKEN in Script Properties:",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = bearerTokenInput,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFamily,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        TextButton(
                            onClick = { copyToClipboard(context, "BRIDGE_SECRET_TOKEN", bearerTokenInput) }
                        ) {
                            Text("Copy Token")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showScriptCode = !showScriptCode }
                    .padding(vertical = 6.dp)
            ) {
                Text(
                    text = if (showScriptCode) "Hide Apps Script Code" else "Preview Apps Script Code (Code.gs)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    imageVector = if (showScriptCode) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null
                )
            }

            AnimatedVisibility(visible = showScriptCode) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                ) {
                    Text(
                        text = EmailTemplates.APPS_SCRIPT_CODE,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFamily,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = bridgeUrlInput,
                onValueChange = { bridgeUrlInput = it },
                label = { Text("Apps Script Web App URL (HTTPS)") },
                placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("webhook_url_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = bearerTokenInput,
                onValueChange = { bearerTokenInput = it },
                label = { Text("Secret Bearer Token (min 12 chars)") },
                placeholder = { Text("Matches BRIDGE_SECRET_TOKEN in Apps Script") },
                singleLine = true,
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                trailingIcon = {
                    Row {
                        IconButton(onClick = { bearerTokenInput = generateStrongToken() }) {
                            Icon(Icons.Filled.Casino, contentDescription = "Generate strong token")
                        }
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(
                                imageVector = if (showToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "Toggle token visibility"
                            )
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("bearer_token_input")
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = sheetUrlInput,
                onValueChange = { sheetUrlInput = it },
                label = { Text("Optional: Google Sheet CSV Export URL (HTTPS)") },
                placeholder = { Text("https://docs.google.com/spreadsheets/d/.../export?format=csv") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.TableChart, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sheet_csv_url_input")
            )

            if (!bridgeStatusMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = bridgeStatusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (bridgeStatusMessage.startsWith("Verified") ||
                        bridgeStatusMessage.startsWith("Credentials saved") ||
                        bridgeStatusMessage.startsWith("Generated")
                    ) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { onTestBridge(bridgeUrlInput, bearerTokenInput) },
                    enabled = !isTesting,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("test_bridge_button")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("Test Bridge")
                }
                Button(
                    onClick = {
                        onSaveCredentials(bridgeUrlInput, bearerTokenInput, sheetUrlInput)
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("save_bridge_button")
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save Vault")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FallbackDiscoverySheet(
    activeDistrict: String,
    reasonMessage: String?,
    isBridgeConfigured: Boolean,
    isAdminRole: Boolean,
    currentBearerToken: String,
    onGenerateAndStageToken: () -> String,
    onOpenSetup: () -> Unit,
    onExtractSnippet: (String) -> Unit,
    onRetryLiveSearch: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var snippetText by remember { mutableStateOf("") }
    var stagedToken by remember(currentBearerToken) { mutableStateOf(currentBearerToken) }
    var scriptCopied by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Lead Discovery Assistant · $activeDistrict",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = reasonMessage ?: "Use the 1-Click Apps Script Search Bridge or paste search snippets/URLs below to extract verified corporate leads.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close lead assistant")
                }
            }

            if (!isBridgeConfigured) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Text(
                            text = "Option 1: 1-Click Apps Script Search + Mailer Setup",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Deploy our built-in Google Apps Script once on script.google.com so tapping 'Find Leads' automatically crawls $activeDistrict factories & sends emails via Gmail.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    if (isAdminRole) {
                                        val token = if (stagedToken.trim().length >= 12) stagedToken.trim() else onGenerateAndStageToken()
                                        stagedToken = token
                                    }
                                    copyToClipboard(context, "Search + Mailer Script", EmailTemplates.APPS_SCRIPT_CODE)
                                    scriptCopied = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("fallback_copy_script_button")
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy Script + Token", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onOpenSetup()
                                },
                                modifier = Modifier.testTag("fallback_open_setup_button")
                            ) {
                                Text(if (isAdminRole) "Paste URL" else "Admin Setup", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (scriptCopied && stagedToken.isNotBlank()) {
                            Text(
                                text = "BRIDGE_SECRET_TOKEN: $stagedToken",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFamily
                            )
                        }
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Text(
                        text = "Option 2: Smart Snippet / URL Extractor (Offline Fallback)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Paste Google Search results, Google Maps business cards, or directory lines for $activeDistrict. RiskPulse extracts Company Name, Email, Website, Source URL & Phone and removes duplicates.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = snippetText,
                        onValueChange = { snippetText = it },
                        placeholder = {
                            Text("Example:\nBharat Precision Auto Ltd | Sector 18 $activeDistrict\nhttps://bharatprecision.in/contact\nhr@bharatprecision.in  +91-9811022334")
                        },
                        minLines = 5,
                        maxLines = 9,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("snippet_extractor_input")
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isBridgeConfigured) {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onRetryLiveSearch()
                                },
                                modifier = Modifier.testTag("retry_live_search_button")
                            ) {
                                Text("Retry Live Search")
                            }
                        }
                        Button(
                            onClick = { onExtractSnippet(snippetText) },
                            enabled = snippetText.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("extract_snippet_leads_button")
                        ) {
                            Text("Extract & Save Leads")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddManualLeadDialog(
    activeDistrict: String,
    onAdd: (
        company: String,
        industry: String,
        role: String,
        email: String,
        district: String,
        website: String,
        phone: String
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var company by remember { mutableStateOf("") }
    var district by remember { mutableStateOf(activeDistrict) }
    var industry by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var website by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Verified B2B Lead") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = company,
                    onValueChange = { company = it },
                    label = { Text("Company / Plant Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("manual_company_input")
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Work Email *") },
                    placeholder = { Text("hr@company.in") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("manual_email_input")
                )
                OutlinedTextField(
                    value = district,
                    onValueChange = { district = it },
                    label = { Text("District") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = industry,
                    onValueChange = { industry = it },
                    label = { Text("Industry") },
                    placeholder = { Text("Auto Components / Pharma / Packaging") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = role,
                    onValueChange = { role = it },
                    label = { Text("Contact Role") },
                    placeholder = { Text("Plant HR / Finance Head") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = website,
                    onValueChange = { website = it },
                    label = { Text("Website (Optional)") },
                    placeholder = { Text("https://company.in") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("manual_website_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone (Optional)") },
                    placeholder = { Text("+91-98XXXXXXXX") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("manual_phone_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onAdd(company, industry, role, email, district, website, phone)
                    onDismiss()
                },
                enabled = company.isNotBlank() && email.contains("@"),
                modifier = Modifier.testTag("confirm_add_lead_button")
            ) {
                Text("Add Lead")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddDistrictsDialog(
    onAddDistricts: (rawInput: String, region: String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    var region by remember { mutableStateOf("Pan-India") }
    val quickHubs = listOf("Surat", "Vadodara", "Nashik", "Hosur", "Baddi", "Rudrapur", "Jamshedpur", "Jaipur")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Pan-India Districts") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter one or comma-separated industrial districts to append to your queue.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text("District(s)") },
                    placeholder = { Text("Surat, Vadodara, Nashik") },
                    modifier = Modifier.fillMaxWidth().testTag("add_districts_input")
                )
                OutlinedTextField(
                    value = region,
                    onValueChange = { region = it },
                    label = { Text("State / Corridor") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Quick Add Hubs",
                    style = MaterialTheme.typography.labelMedium
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    quickHubs.forEach { hub ->
                        SuggestionChip(
                            onClick = {
                                val current = input.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                                if (hub !in current) {
                                    input = (current + hub).joinToString(", ")
                                }
                            },
                            label = { Text("+ $hub", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onAddDistricts(input, region)
                    onDismiss()
                },
                enabled = input.isNotBlank(),
                modifier = Modifier.testTag("confirm_add_districts_button")
            ) {
                Text("Add to Queue")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun EmailPreviewDialog(
    lead: LeadEntity,
    initialVariant: SubjectVariant,
    onMarkSent: (LeadEntity, SubjectVariant, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedVariant by remember { mutableStateOf(initialVariant) }
    val subject = EmailTemplates.renderSubject(lead.companyName, selectedVariant)
    val body = EmailTemplates.renderBody(lead.companyName)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Email Preview", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "${lead.companyName} (${lead.email})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    SubjectVariant.entries.forEach { variant ->
                        FilterChip(
                            selected = selectedVariant == variant,
                            onClick = { selectedVariant = variant },
                            label = { Text(variant.label) }
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "SUBJECT",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = subject,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val launched = launchEmailIntent(context, lead.email, subject, body)
                    onMarkSent(
                        lead,
                        selectedVariant,
                        if (launched) "Mailto Launch" else "Copy Draft"
                    )
                    onDismiss()
                }
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Email & Mark Sent")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    copyToClipboard(context, "Subject + Body", "Subject: $subject\n\n$body")
                    onMarkSent(lead, selectedVariant, "Copy & Mark Sent")
                    onDismiss()
                }
            ) {
                Text("Copy & Mark Sent")
            }
        }
    )
}

@Composable
fun PasteImportDialog(
    title: String,
    hint: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text(hint) },
                minLines = 6,
                maxLines = 12,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(text)
                    onDismiss()
                },
                enabled = text.isNotBlank()
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AdminElevationDialog(
    onVerifyPin: (pin: String, onSuccess: () -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Advisor Admin Verification") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Settings, Gmail Bridge credentials, and master client database exports are restricted to Advisor Admin.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 8 && it.all { ch -> ch.isDigit() }) pin = it },
                    label = { Text("Enter Access PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_elevation_pin_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onVerifyPin(pin) { onDismiss() } },
                enabled = pin.length >= 4
            ) {
                Text("Unlock Admin")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun BackupPassphraseDialog(
    title: String,
    subtitle: String,
    confirmLabel: String,
    onConfirm: (passphrase: String) -> Unit,
    onDismiss: () -> Unit
) {
    var passphrase by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Encryption Passphrase (min 6 chars)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(passphrase)
                    onDismiss()
                },
                enabled = passphrase.length >= 6
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ChangePinDialog(
    onChangePin: (currentPin: String, newPin: String) -> Boolean,
    onDismiss: () -> Unit
) {
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change Security PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = currentPin,
                    onValueChange = { if (it.length <= 8 && it.all { ch -> ch.isDigit() }) currentPin = it },
                    label = { Text("Current PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newPin,
                    onValueChange = { if (it.length <= 8 && it.all { ch -> ch.isDigit() }) newPin = it },
                    label = { Text("New PIN (4–8 digits)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (onChangePin(currentPin, newPin)) {
                        onDismiss()
                    }
                },
                enabled = currentPin.length >= 4 && newPin.length >= 4
            ) {
                Text("Update PIN")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
