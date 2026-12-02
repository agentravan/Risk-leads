package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.db.LeadStatus
import com.example.domain.EmailTemplates
import com.example.ui.RiskPulseUiState
import com.example.ui.theme.Crimson100
import com.example.ui.theme.Crimson900
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.Teal100
import com.example.ui.theme.Teal900
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RepliesScreen(
    uiState: RiskPulseUiState,
    onSyncReplies: () -> Unit,
    onRecordReply: (email: String, replyText: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val sentOrReplied = uiState.allLeads.filter {
        it.status == LeadStatus.SENT || it.status == LeadStatus.REPLIED
    }
    val repliedCount = uiState.allLeads.count { it.status == LeadStatus.REPLIED }
    val optedOutCount = uiState.allLeads.count { it.status == LeadStatus.OPTED_OUT }
    val awaitingCount = uiState.allLeads.count { it.status == LeadStatus.SENT }

    var emailInput by remember { mutableStateOf("") }
    var replyInput by remember { mutableStateOf("") }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        // KPI Summary Row
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = Teal100,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("REPLIED", style = MaterialTheme.typography.labelSmall, color = Teal900)
                        Text(
                            text = "$repliedCount",
                            style = MaterialTheme.typography.headlineSmall,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            color = Teal900
                        )
                    }
                }
                Surface(
                    color = Crimson100,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("OPTED-OUT", style = MaterialTheme.typography.labelSmall, color = Crimson900)
                        Text(
                            text = "$optedOutCount",
                            style = MaterialTheme.typography.headlineSmall,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            color = Crimson900
                        )
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("AWAITING", style = MaterialTheme.typography.labelSmall)
                        Text(
                            text = "$awaitingCount",
                            style = MaterialTheme.typography.headlineSmall,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Gmail Sync Action
        item {
            OutlinedButton(
                onClick = onSyncReplies,
                enabled = !uiState.isSyncingReplies,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sync_replies_button")
            ) {
                if (uiState.isSyncingReplies) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                } else {
                    Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Sync Inbox Replies via Gmail Bridge")
            }
        }

        // Reply Tracker / Simulator Panel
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
                        text = "Reply Tracker & Auto Opt-Out Guard",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Paste or simulate an incoming reply. Replies containing \"No\" automatically mark the lead Opted-Out and stop all future follow-ups.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (sentOrReplied.isNotEmpty()) {
                        Text(
                            text = "Quick-Pick Sent Lead:",
                            style = MaterialTheme.typography.labelSmall
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            sentOrReplied.take(10).forEach { lead ->
                                FilterChip(
                                    selected = emailInput.equals(lead.email, ignoreCase = true),
                                    onClick = { emailInput = lead.email },
                                    label = { Text(lead.companyName, maxLines = 1) }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = emailInput,
                        onValueChange = { emailInput = it },
                        label = { Text("Lead Email") },
                        placeholder = { Text("hr@company.in") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reply_email_input")
                    )

                    OutlinedTextField(
                        value = replyInput,
                        onValueChange = { replyInput = it },
                        label = { Text("Incoming Reply Text") },
                        placeholder = { Text("e.g. 'Yes, share quotes' or 'No, not relevant'") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reply_text_input")
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SuggestionChip(
                            onClick = { replyInput = "Yes, our WC and GMC renew next month. Let's talk Thursday." },
                            label = { Text("Sample: Interested") }
                        )
                        SuggestionChip(
                            onClick = { replyInput = "No thanks, please remove us from follow-ups." },
                            label = { Text("Sample: Reply 'No'") }
                        )
                    }

                    val previewOptOut = EmailTemplates.isOptOutReply(replyInput)
                    if (replyInput.isNotBlank()) {
                        Text(
                            text = if (previewOptOut) {
                                "Detected 'No' / Opt-Out -> Will mark OPTED-OUT & block follow-ups"
                            } else {
                                "Positive / Active Reply -> Will mark REPLIED"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (previewOptOut) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
                        )
                    }

                    Button(
                        onClick = {
                            onRecordReply(emailInput, replyInput)
                            replyInput = ""
                        },
                        enabled = emailInput.contains("@") && replyInput.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("process_reply_button")
                    ) {
                        Icon(Icons.Filled.MarkEmailRead, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Process & Log Reply")
                    }
                }
            }
        }

        // Reply Feed
        item {
            Text(
                text = "Reply Log (${uiState.replyEvents.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (uiState.replyEvents.isEmpty()) {
            item {
                Text(
                    text = "No replies recorded yet. Sync from Gmail Bridge or test with a sample reply above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(uiState.replyEvents, key = { it.id }) { event ->
                val timeStr = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(event.timestamp))
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = event.companyName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = event.leadEmail,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                color = if (event.detectedOptOut) Crimson100 else Teal100,
                                shape = MaterialTheme.shapes.extraSmall
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (event.detectedOptOut) Icons.Filled.Block else Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = if (event.detectedOptOut) Crimson900 else Teal900,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (event.detectedOptOut) "Opted-Out" else "Replied",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (event.detectedOptOut) Crimson900 else Teal900,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Text(
                            text = "\"${event.replyText}\"",
                            style = MaterialTheme.typography.bodyMedium
                        )

                        Text(
                            text = "${event.source} · $timeStr",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
