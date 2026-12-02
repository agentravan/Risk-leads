package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ManageSearch
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.db.LeadEntity
import com.example.data.db.LeadStatus
import com.example.domain.EmailTemplates
import com.example.domain.SubjectVariant
import com.example.ui.DistrictStats
import com.example.ui.RiskPulseUiState
import com.example.ui.components.AdvisorHeroBanner
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun QueueScreen(
    uiState: RiskPulseUiState,
    onFindLeads: () -> Unit,
    onRetryDistrictSearch: (String) -> Unit,
    onOpenSnippetExtractor: () -> Unit,
    onSyncGoogleSheet: () -> Unit,
    onSelectDistrict: (String) -> Unit,
    onAdvanceDistrict: () -> Unit,
    onOpenAddDistrict: () -> Unit,
    onOpenAddLead: () -> Unit,
    onOpenCsvImport: () -> Unit,
    onOpenSetup: () -> Unit,
    onPreviewLead: (LeadEntity, SubjectVariant) -> Unit,
    onUpdateLeadStatus: (LeadEntity, LeadStatus) -> Unit,
    onDeleteLead: (LeadEntity) -> Unit,
    onSkipAllPending: () -> Unit,
    onSetStatusFilter: (LeadStatus?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeStats = uiState.activeDistrictStats
    val isBridgeConnected = uiState.settings.isBridgeConfigured
    val defaultVariant = EmailTemplates.selectVariant(
        uiState.settings.subjectMode,
        uiState.settings.subjectRotationCursor
    )

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            AdvisorHeroBanner(
                activeDistrict = uiState.activeDistrict,
                stats = activeStats,
                isBridgeConnected = isBridgeConnected,
                onOpenSetup = onOpenSetup
            )
        }

        // District Queue Section
        item {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(
                        text = "Pan-India District Queue",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Strict 1-district mode: clear all pending leads before moving next",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = onOpenAddDistrict,
                    modifier = Modifier.testTag("add_district_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("District")
                }
            }
        }

        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(uiState.districts, key = { it.district.name }) { item ->
                    val isActive = item.district.name.equals(uiState.activeDistrict, ignoreCase = true)
                    val isLocked = !isActive && (activeStats?.pendingCount ?: 0) > 0
                    DistrictQueueChip(
                        stats = item,
                        isActive = isActive,
                        isLocked = isLocked,
                        onClick = { onSelectDistrict(item.district.name) }
                    )
                }
            }
        }

        // Primary Auto-Discovery + Sheet / Extractor / CSV / Manual Workflow
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onFindLeads,
                    enabled = !uiState.isSyncingLeads,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("find_leads_button")
                ) {
                    if (uiState.isSyncingLeads) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Searching ${uiState.activeDistrict} factories...")
                    } else {
                        Icon(
                            Icons.Filled.ManageSearch,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Find Leads: ${uiState.activeDistrict}")
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onSyncGoogleSheet,
                        enabled = !uiState.isSyncingLeads,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("sync_sheet_leads_button")
                    ) {
                        Icon(Icons.Filled.CloudSync, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Sheet", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = onOpenSnippetExtractor,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("open_extractor_button")
                    ) {
                        Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Extractor", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = onOpenCsvImport,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_csv_button")
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("CSV", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = onOpenAddLead,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("manual_lead_button")
                    ) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }

                // Retry Queue Banner (shown if any district search hit offline/unconfigured/rate-limit)
                if (uiState.retryQueueDistricts.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Retry Queue: ${uiState.retryQueueDistricts.joinToString(", ")}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = "Live search paused earlier — tap Retry after bridge setup or paste snippets.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                )
                            }
                            TextButton(
                                onClick = {
                                    onRetryDistrictSearch(uiState.retryQueueDistricts.first())
                                },
                                modifier = Modifier.testTag("retry_queue_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Retry")
                            }
                        }
                    }
                }

                // Live Discovery Status Logs
                if (uiState.discoveryLogs.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "DISCOVERY STATUS LOG",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = JetBrainsMonoFamily,
                                color = MaterialTheme.colorScheme.primary
                            )
                            uiState.discoveryLogs.takeLast(3).forEach { logLine ->
                                Text(
                                    text = "• $logLine",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = JetBrainsMonoFamily
                                )
                            }
                        }
                    }
                }

                // Advance District Gate Card
                val pending = activeStats?.pendingCount ?: 0
                val total = activeStats?.totalLeads ?: 0
                val nextName = uiState.nextDistrictInQueue?.district?.name
                Surface(
                    color = if (uiState.canAdvanceDistrict) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (uiState.canAdvanceDistrict) Icons.Filled.CheckCircle else Icons.Filled.Lock,
                                contentDescription = null,
                                tint = if (uiState.canAdvanceDistrict) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    total == 0 -> "Tap Find Leads, sync Google Sheet, or use Extractor in ${uiState.activeDistrict}."
                                    pending > 0 -> "$pending pending lead(s) left in ${uiState.activeDistrict} before next district."
                                    nextName != null -> "${uiState.activeDistrict} cleared! Ready for $nextName."
                                    else -> "${uiState.activeDistrict} cleared! Add more Pan-India districts."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        if (uiState.canAdvanceDistrict && nextName != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = onAdvanceDistrict,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    contentColor = MaterialTheme.colorScheme.onTertiary
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("advance_district_button")
                            ) {
                                Text("Next: $nextName", style = MaterialTheme.typography.labelSmall)
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(14.dp))
                            }
                        } else if (pending > 0) {
                            TextButton(
                                onClick = onSkipAllPending,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("Skip All", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        // Search & Filter Bar
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Search company, industry, email, website, phone...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    FilterChip(
                        selected = uiState.statusFilter == null,
                        onClick = { onSetStatusFilter(null) },
                        label = { Text("All (${uiState.activeDistrictLeads.size})") }
                    )
                    LeadStatus.entries.forEach { st ->
                        val count = uiState.activeDistrictLeads.count { it.status == st }
                        FilterChip(
                            selected = uiState.statusFilter == st,
                            onClick = { onSetStatusFilter(if (uiState.statusFilter == st) null else st) },
                            label = { Text("${st.label} ($count)") }
                        )
                    }
                }
            }
        }

        // Leads List or Empty State
        if (uiState.filteredActiveLeads.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Business,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (uiState.activeDistrictLeads.isEmpty()) {
                                "Ready to discover ${uiState.activeDistrict} factories & offices"
                            } else {
                                "No leads match current filter"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap Find Leads to search via Apps Script Bridge, or paste Google Search/Maps results into Smart Snippet Extractor.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (uiState.activeDistrictLeads.isEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onFindLeads) {
                                    Text("Find Leads")
                                }
                                OutlinedButton(onClick = onOpenSnippetExtractor) {
                                    Text("Snippet Extractor")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            items(uiState.filteredActiveLeads, key = { it.id }) { lead ->
                LeadCard(
                    lead = lead,
                    onPreviewEmail = { onPreviewLead(lead, defaultVariant) },
                    onToggleSkip = {
                        val next = if (lead.status == LeadStatus.SKIPPED) LeadStatus.PENDING else LeadStatus.SKIPPED
                        onUpdateLeadStatus(lead, next)
                    },
                    onDelete = { onDeleteLead(lead) }
                )
            }
        }
    }
}

@Composable
private fun DistrictQueueChip(
    stats: DistrictStats,
    isActive: Boolean,
    isLocked: Boolean,
    onClick: () -> Unit
) {
    val containerColor = when {
        isActive -> MaterialTheme.colorScheme.primary
        stats.district.isCompleted || stats.isCleared -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surface
    }
    val contentColor = when {
        isActive -> MaterialTheme.colorScheme.onPrimary
        stats.district.isCompleted || stats.isCleared -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.medium,
        border = if (!isActive) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag("district_chip_${stats.district.name.lowercase()}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            if (stats.district.isCompleted || stats.isCleared) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Cleared",
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            } else if (isLocked) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "Locked",
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Column {
                Text(
                    text = stats.district.name,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (stats.totalLeads == 0) stats.district.stateOrRegion else "${stats.pendingCount} pending · ${stats.totalLeads} total",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = contentColor.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LeadCard(
    lead: LeadEntity,
    onPreviewEmail: () -> Unit,
    onToggleSkip: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lead_card_${lead.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = lead.companyName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${lead.industry} · ${lead.contactRole}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                StatusPill(status = lead.status)
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = lead.email,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = JetBrainsMonoFamily,
                color = MaterialTheme.colorScheme.primary
            )

            if (lead.website.isNotBlank() || lead.phone.isNotBlank() || lead.sourceUrl.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (lead.phone.isNotBlank()) {
                        AssistChip(
                            onClick = {
                                val telIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${lead.phone}"))
                                context.startActivity(telIntent)
                            },
                            leadingIcon = { Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            label = { Text(lead.phone, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    if (lead.website.isNotBlank()) {
                        AssistChip(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(lead.website)))
                                }
                            },
                            leadingIcon = { Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            label = {
                                Text(
                                    text = lead.website.removePrefix("https://").removePrefix("http://").trimEnd('/'),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                    if (lead.sourceUrl.isNotBlank() && lead.sourceUrl != lead.website) {
                        AssistChip(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(lead.sourceUrl)))
                                }
                            },
                            leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            label = { Text("Source", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            if (!lead.lastReplySnippet.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.extraSmall,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Reply: \"${lead.lastReplySnippet}\"",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = onPreviewEmail,
                        enabled = lead.status != LeadStatus.OPTED_OUT,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (lead.status == LeadStatus.OPTED_OUT) "Opted Out" else "Preview & Send",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (lead.status == LeadStatus.PENDING || lead.status == LeadStatus.SKIPPED) {
                        TextButton(
                            onClick = onToggleSkip,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (lead.status == LeadStatus.SKIPPED) "Restore" else "Skip",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Delete lead",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
