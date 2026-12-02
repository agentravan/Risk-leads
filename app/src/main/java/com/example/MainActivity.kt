package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.LocationCity
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.SettingsBackupRestore
import androidx.compose.material.icons.outlined.LocationCity
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.db.LeadEntity
import com.example.data.db.LeadStatus
import com.example.domain.SubjectVariant
import com.example.ui.AppTab
import com.example.ui.RiskPulseViewModel
import com.example.ui.components.AddDistrictsDialog
import com.example.ui.components.AddManualLeadDialog
import com.example.ui.components.AdminElevationDialog
import com.example.ui.components.EmailPreviewDialog
import com.example.ui.components.FallbackDiscoverySheet
import com.example.ui.components.PasteImportDialog
import com.example.ui.components.SetupGuideSheet
import com.example.ui.screens.DataSetupScreen
import com.example.ui.screens.LockScreen
import com.example.ui.screens.OutreachScreen
import com.example.ui.screens.QueueScreen
import com.example.ui.screens.RepliesScreen
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.RiskPulseTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RiskPulseTheme {
                RiskPulseApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RiskPulseApp(
    viewModel: RiskPulseViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    if (!uiState.isUnlocked) {
        Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { innerPadding ->
            LockScreen(
                isPinConfigured = uiState.isPinConfigured,
                canUseBiometric = viewModel.canUseBiometric(context),
                biometricEnabled = uiState.biometricEnabled,
                authErrorMessage = uiState.authErrorMessage,
                onSetupPin = viewModel::setupInitialPin,
                onUnlockWithPin = viewModel::unlockWithPin,
                onTriggerBiometric = { role -> viewModel.triggerBiometricUnlock(context, role) },
                modifier = Modifier.padding(innerPadding)
            )
        }
        return
    }

    var currentTab by remember { mutableStateOf(AppTab.QUEUE) }
    var showSetupSheet by remember { mutableStateOf(false) }
    var showAddLeadDialog by remember { mutableStateOf(false) }
    var showAddDistrictDialog by remember { mutableStateOf(false) }
    var showCsvPasteDialog by remember { mutableStateOf(false) }
    var showAdminElevationDialog by remember { mutableStateOf(false) }
    var previewTarget by remember { mutableStateOf<Pair<LeadEntity, SubjectVariant>?>(null) }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    if (currentTab != AppTab.QUEUE) {
        BackHandler {
            currentTab = AppTab.QUEUE
        }
    }

    val pendingCount = uiState.activeDistrictStats?.pendingCount ?: 0
    val repliedCount = uiState.allLeads.count { it.status == LeadStatus.REPLIED }

    val openSetupSafely: () -> Unit = {
        if (uiState.isAdminRole) {
            showSetupSheet = true
        } else {
            showAdminElevationDialog = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "RiskPulse",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = MaterialTheme.shapes.extraSmall
                            ) {
                                Text(
                                    text = uiState.activeDistrict,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFamily,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                color = if (uiState.isAdminRole) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                shape = MaterialTheme.shapes.extraSmall
                            ) {
                                Text(
                                    text = if (uiState.isAdminRole) "Admin" else "Rep",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = openSetupSafely,
                            modifier = Modifier.testTag("topbar_setup_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.RocketLaunch,
                                contentDescription = "Hardened Bridge Setup"
                            )
                        }
                        IconButton(
                            onClick = viewModel::lockApp,
                            modifier = Modifier.testTag("topbar_lock_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Lock App"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    TabIcon(
                                        tab = tab,
                                        selected = selected,
                                        pendingCount = pendingCount,
                                        repliedCount = repliedCount
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    TabIcon(
                                        tab = tab,
                                        selected = selected,
                                        pendingCount = pendingCount,
                                        repliedCount = repliedCount
                                    )
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_${tab.route}")
                            )
                        }
                    }
                }

                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                ) {
                    val contentModifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 840.dp)

                    when (currentTab) {
                        AppTab.QUEUE -> QueueScreen(
                            uiState = uiState,
                            onFindLeads = viewModel::findLeadsForActiveDistrict,
                            onRetryDistrictSearch = viewModel::retryPendingDistrictSearch,
                            onOpenSnippetExtractor = { viewModel.openFallbackDiscoverySheet() },
                            onSyncGoogleSheet = viewModel::syncLeadsFromGoogleSheet,
                            onSelectDistrict = viewModel::selectDistrict,
                            onAdvanceDistrict = viewModel::advanceToNextDistrict,
                            onOpenAddDistrict = { showAddDistrictDialog = true },
                            onOpenAddLead = { showAddLeadDialog = true },
                            onOpenCsvImport = { showCsvPasteDialog = true },
                            onOpenSetup = openSetupSafely,
                            onPreviewLead = { lead, variant -> previewTarget = lead to variant },
                            onUpdateLeadStatus = viewModel::updateLeadStatus,
                            onDeleteLead = viewModel::deleteLead,
                            onSkipAllPending = viewModel::skipAllPendingInActiveDistrict,
                            onSetStatusFilter = viewModel::setStatusFilter,
                            onSearchQueryChange = viewModel::setSearchQuery,
                            modifier = contentModifier
                        )
                        AppTab.OUTREACH -> OutreachScreen(
                            uiState = uiState,
                            onSetSubjectMode = viewModel::setSubjectMode,
                            onSetDelaySeconds = viewModel::setDelaySeconds,
                            onSetDailyCap = viewModel::setDailyCap,
                            onStartBatch = viewModel::startBatchRunner,
                            onStopBatch = viewModel::stopBatchRunner,
                            onMarkSingleSent = viewModel::markSingleLeadSentManually,
                            onOpenSetup = openSetupSafely,
                            modifier = contentModifier
                        )
                        AppTab.REPLIES -> RepliesScreen(
                            uiState = uiState,
                            onSyncReplies = viewModel::syncRepliesFromBridge,
                            onRecordReply = { email, reply ->
                                viewModel.recordIncomingReply(email, reply)
                            },
                            modifier = contentModifier
                        )
                        AppTab.DATA -> DataSetupScreen(
                            uiState = uiState,
                            buildCsvExport = viewModel::buildCsvExport,
                            buildEncryptedJsonBackup = viewModel::buildEncryptedJsonBackup,
                            onImportCsvText = viewModel::importCsvText,
                            onRestoreJson = viewModel::restoreFromJson,
                            onGenerateAndStageToken = viewModel::generateAndStageBridgeToken,
                            onOpenSetupSheet = openSetupSafely,
                            onRequestAdminElevation = { showAdminElevationDialog = true },
                            onSwitchToFieldRep = viewModel::switchToFieldRepRole,
                            onLockApp = viewModel::lockApp,
                            onChangePin = viewModel::changeAccessPin,
                            modifier = contentModifier
                        )
                    }
                }
            }
        }
    }

    if (showSetupSheet) {
        SetupGuideSheet(
            currentBridgeUrl = uiState.settings.appsScriptUrl,
            currentBearerToken = uiState.settings.bridgeBearerToken,
            currentSheetUrl = uiState.settings.googleSheetUrl,
            isTesting = uiState.isTestingBridge,
            bridgeStatusMessage = uiState.bridgeStatusMessage,
            onGenerateAndStageToken = viewModel::generateAndStageBridgeToken,
            onSaveCredentials = viewModel::saveBridgeCredentials,
            onTestBridge = { url, token -> viewModel.testAppsScriptBridge(url, token) },
            onDismiss = { showSetupSheet = false }
        )
    }

    if (uiState.showFallbackDiscoverySheet) {
        FallbackDiscoverySheet(
            activeDistrict = uiState.activeDistrict,
            reasonMessage = uiState.fallbackReasonMessage,
            isBridgeConfigured = uiState.settings.isBridgeConfigured,
            isAdminRole = uiState.isAdminRole,
            currentBearerToken = uiState.settings.bridgeBearerToken,
            onGenerateAndStageToken = viewModel::generateAndStageBridgeToken,
            onOpenSetup = openSetupSafely,
            onExtractSnippet = viewModel::extractAndImportFromSnippet,
            onRetryLiveSearch = viewModel::findLeadsForActiveDistrict,
            onDismiss = viewModel::dismissFallbackDiscoverySheet
        )
    }

    if (showAddLeadDialog) {
        AddManualLeadDialog(
            activeDistrict = uiState.activeDistrict,
            onAdd = { company, industry, role, email, district, website, phone ->
                viewModel.addManualLead(company, industry, role, email, district, website, phone)
            },
            onDismiss = { showAddLeadDialog = false }
        )
    }

    if (showAddDistrictDialog) {
        AddDistrictsDialog(
            onAddDistricts = { raw, region -> viewModel.addDistricts(raw, region) },
            onDismiss = { showAddDistrictDialog = false }
        )
    }

    if (showCsvPasteDialog) {
        PasteImportDialog(
            title = "Import Verified CSV Leads",
            hint = "Company Name,District,Industry,Contact Role,Email\nApex Stampings,${uiState.activeDistrict},Auto Parts,HR Head,hr@apexstampings.in",
            confirmLabel = "Import",
            onConfirm = viewModel::importCsvText,
            onDismiss = { showCsvPasteDialog = false }
        )
    }

    if (showAdminElevationDialog) {
        AdminElevationDialog(
            onVerifyPin = { pin, onSuccess ->
                viewModel.elevateToAdminWithPin(pin, onSuccess)
            },
            onDismiss = { showAdminElevationDialog = false }
        )
    }

    previewTarget?.let { (lead, variant) ->
        EmailPreviewDialog(
            lead = lead,
            initialVariant = variant,
            onMarkSent = viewModel::markSingleLeadSentManually,
            onDismiss = { previewTarget = null }
        )
    }
}

@Composable
private fun TabIcon(
    tab: AppTab,
    selected: Boolean,
    pendingCount: Int,
    repliedCount: Int
) {
    val icon = when (tab) {
        AppTab.QUEUE -> if (selected) Icons.Filled.LocationCity else Icons.Outlined.LocationCity
        AppTab.OUTREACH -> if (selected) Icons.AutoMirrored.Filled.Send else Icons.AutoMirrored.Outlined.Send
        AppTab.REPLIES -> if (selected) Icons.Filled.MarkEmailRead else Icons.Outlined.MarkEmailRead
        AppTab.DATA -> if (selected) Icons.Filled.SettingsBackupRestore else Icons.Outlined.SettingsBackupRestore
    }

    val badgeCount = when (tab) {
        AppTab.OUTREACH -> pendingCount
        AppTab.REPLIES -> repliedCount
        else -> 0
    }

    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(badgeCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = tab.label, modifier = Modifier.size(22.dp))
        }
    } else {
        Icon(imageVector = icon, contentDescription = tab.label, modifier = Modifier.size(22.dp))
    }
}
