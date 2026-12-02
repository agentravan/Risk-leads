package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.db.LeadEntity
import com.example.data.db.LeadStatus
import com.example.domain.EmailTemplates
import com.example.domain.SubjectSelectionMode
import com.example.domain.SubjectVariant
import com.example.ui.RiskPulseUiState
import com.example.ui.components.copyToClipboard
import com.example.ui.components.launchEmailIntent
import com.example.ui.theme.JetBrainsMonoFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun OutreachScreen(
    uiState: RiskPulseUiState,
    onSetSubjectMode: (SubjectSelectionMode) -> Unit,
    onSetDelaySeconds: (Int) -> Unit,
    onSetDailyCap: (Int) -> Unit,
    onStartBatch: (allowLocal: Boolean) -> Unit,
    onStopBatch: () -> Unit,
    onMarkSingleSent: (LeadEntity, SubjectVariant, String) -> Unit,
    onOpenSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val settings = uiState.settings
    val isBridgeConnected = settings.isBridgeConfigured
    val nextLead = uiState.nextPendingLead
    val previewCompany = nextLead?.companyName ?: "{{Company Name}}"
    val previewVariant = EmailTemplates.selectVariant(settings.subjectMode, settings.subjectRotationCursor)
    val previewSubject = EmailTemplates.renderSubject(previewCompany, previewVariant)
    val previewBody = EmailTemplates.renderBody(previewCompany)
    val pendingCount = uiState.activeDistrictStats?.pendingCount ?: 0

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        // Batch Queue Runner Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Batch Queue Runner · ${uiState.activeDistrict}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isBridgeConnected) {
                                    "Connected to Gmail Bridge — background sending active"
                                } else {
                                    "Out-of-box mode — use Email App, Copy, or Queue Assist"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!isBridgeConnected) {
                            TextButton(onClick = onOpenSetup) {
                                Icon(Icons.Filled.RocketLaunch, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Link Gmail")
                            }
                        }
                    }

                    // Quota & Rate Limit Controls
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("PENDING IN DISTRICT", style = MaterialTheme.typography.labelSmall)
                                Text(
                                    text = "$pendingCount",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("SENT TODAY / CAP", style = MaterialTheme.typography.labelSmall)
                                Text(
                                    text = "${settings.sentTodayCount} / ${settings.dailyCap}",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Column {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Safe Delay Between Emails", style = MaterialTheme.typography.labelMedium)
                            Text(
                                text = "${settings.delaySeconds}s",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = JetBrainsMonoFamily
                            )
                        }
                        Slider(
                            value = settings.delaySeconds.toFloat(),
                            onValueChange = { onSetDelaySeconds(it.roundToInt()) },
                            valueRange = 2f..30f,
                            enabled = !uiState.runner.isRunning
                        )
                    }

                    Column {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Daily Safety Cap", style = MaterialTheme.typography.labelMedium)
                            Text(
                                text = "${settings.dailyCap} emails/day",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = JetBrainsMonoFamily
                            )
                        }
                        Slider(
                            value = settings.dailyCap.toFloat(),
                            onValueChange = { onSetDailyCap((it.roundToInt() / 5) * 5) },
                            valueRange = 10f..100f,
                            enabled = !uiState.runner.isRunning
                        )
                    }

                    if (uiState.runner.isRunning) {
                        val r = uiState.runner
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Text(
                                    text = "${r.modeLabel}: ${r.processedInRun}/${r.totalInRun} processed",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Current: ${r.currentLeadName.orEmpty()} (${r.currentLeadEmail.orEmpty()})",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (r.countdownSeconds > 0) {
                                    Text(
                                        text = "Safe rate-limit pause: next email in ${r.countdownSeconds}s...",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFamily
                                    )
                                }
                                val pct = if (r.totalInRun > 0) r.processedInRun.toFloat() / r.totalInRun else 0f
                                LinearProgressIndicator(
                                    progress = { pct },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (uiState.runner.isRunning) {
                            Button(
                                onClick = onStopBatch,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                ),
                                modifier = Modifier.fillMaxWidth().testTag("stop_batch_button")
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pause / Stop Batch Runner")
                            }
                        } else {
                            Button(
                                onClick = { onStartBatch(true) },
                                enabled = pendingCount > 0,
                                modifier = Modifier.weight(1f).testTag("start_batch_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isBridgeConnected) "Run Live Gmail Batch" else "Run Queue Assist ($pendingCount)")
                            }
                        }
                    }

                    // Instant 1-tap Mailto / Copy fallback for Next Pending Lead
                    if (nextLead != null && !uiState.runner.isRunning) {
                        HorizontalDivider()
                        Text(
                            text = "Next Up: ${nextLead.companyName} (${nextLead.email})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val launched = launchEmailIntent(
                                        context = context,
                                        toEmail = nextLead.email,
                                        subject = previewSubject,
                                        body = previewBody
                                    )
                                    onMarkSingleSent(
                                        nextLead,
                                        previewVariant,
                                        if (launched) "Mailto Launch" else "Copy Draft"
                                    )
                                },
                                modifier = Modifier.weight(1f).testTag("mailto_next_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open Email App", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = {
                                    copyToClipboard(
                                        context,
                                        "Email for ${nextLead.companyName}",
                                        "To: ${nextLead.email}\nSubject: $previewSubject\n\n$previewBody"
                                    )
                                    onMarkSingleSent(nextLead, previewVariant, "Copy & Mark Sent")
                                },
                                modifier = Modifier.weight(1f).testTag("copy_mark_sent_button")
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy & Mark Sent", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        // Subject Rotation & Exact Template Preview Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = "Subject Rotation & Exact Template",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        SubjectSelectionMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.subjectMode == mode,
                                onClick = { onSetSubjectMode(mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "PREVIEW (${previewVariant.label}) · ${if (nextLead != null) "Next Lead" else "Sample Company"}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFamily,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Subject: $previewSubject",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            Text(
                                text = previewBody,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        // Outreach Logs
        item {
            Text(
                text = "Recent Outreach Activity (${uiState.outreachLogs.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (uiState.outreachLogs.isEmpty()) {
            item {
                Text(
                    text = "No emails logged yet. Start the Queue Runner or tap 'Open Email App' above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(uiState.outreachLogs.take(30), key = { it.id }) { log ->
                val timeStr = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(log.timestamp))
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "${log.companyName} (${log.districtName})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = timeStr,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFamily,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = log.subjectUsed,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${log.channel} · ${log.result}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
