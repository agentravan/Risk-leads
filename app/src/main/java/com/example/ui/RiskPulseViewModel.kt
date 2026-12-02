package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.backup.BackupExportManager
import com.example.data.backup.FullBackupPayload
import com.example.data.db.AppDatabase
import com.example.data.db.DistrictEntity
import com.example.data.db.LeadEntity
import com.example.data.db.LeadStatus
import com.example.data.db.OutreachLogEntity
import com.example.data.db.ReplyEventEntity
import com.example.data.leads.RealLeadIngestionRepository
import com.example.data.network.AppsScriptBridgeClient
import com.example.data.prefs.OutreachSettings
import com.example.data.prefs.OutreachSettingsStore
import com.example.domain.EmailTemplates
import com.example.domain.SubjectSelectionMode
import com.example.domain.SubjectVariant
import com.example.security.AppLockManager
import com.example.security.InputSanitizer
import com.example.security.KeystoreCryptoManager
import com.example.security.PinCheckResult
import com.example.security.SecureKeystoreVault
import com.example.security.UserRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppTab(val route: String, val label: String) {
    QUEUE("queue", "Queue"),
    OUTREACH("outreach", "Outreach"),
    REPLIES("replies", "Replies"),
    DATA("data", "Data & Setup")
}

data class RunnerUiState(
    val isRunning: Boolean = false,
    val currentLeadName: String? = null,
    val currentLeadEmail: String? = null,
    val countdownSeconds: Int = 0,
    val processedInRun: Int = 0,
    val totalInRun: Int = 0,
    val modeLabel: String = "Idle"
)

data class DistrictStats(
    val district: DistrictEntity,
    val totalLeads: Int,
    val pendingCount: Int,
    val sentCount: Int,
    val repliedCount: Int,
    val optedOutCount: Int,
    val skippedCount: Int
) {
    val isCleared: Boolean
        get() = totalLeads > 0 && pendingCount == 0
}

data class RiskPulseUiState(
    val isUnlocked: Boolean = false,
    val isPinConfigured: Boolean = false,
    val biometricEnabled: Boolean = true,
    val currentRole: UserRole = UserRole.FIELD_REP,
    val authErrorMessage: String? = null,
    val districts: List<DistrictStats> = emptyList(),
    val activeDistrict: String = "Gurugram",
    val activeDistrictLeads: List<LeadEntity> = emptyList(),
    val allLeads: List<LeadEntity> = emptyList(),
    val outreachLogs: List<OutreachLogEntity> = emptyList(),
    val replyEvents: List<ReplyEventEntity> = emptyList(),
    val settings: OutreachSettings = OutreachSettings(),
    val runner: RunnerUiState = RunnerUiState(),
    val isSyncingLeads: Boolean = false,
    val isSyncingReplies: Boolean = false,
    val isTestingBridge: Boolean = false,
    val bridgeStatusMessage: String? = null,
    val discoveryLogs: List<String> = emptyList(),
    val retryQueueDistricts: Set<String> = emptySet(),
    val showFallbackDiscoverySheet: Boolean = false,
    val fallbackReasonMessage: String? = null,
    val snackbarMessage: String? = null,
    val statusFilter: LeadStatus? = null,
    val searchQuery: String = ""
) {
    val activeDistrictStats: DistrictStats?
        get() = districts.firstOrNull { it.district.name.equals(activeDistrict, ignoreCase = true) }

    val nextPendingLead: LeadEntity?
        get() = activeDistrictLeads.firstOrNull { it.status == LeadStatus.PENDING }

    val canAdvanceDistrict: Boolean
        get() {
            val stats = activeDistrictStats ?: return false
            return stats.totalLeads > 0 && stats.pendingCount == 0
        }

    val nextDistrictInQueue: DistrictStats?
        get() {
            val idx = districts.indexOfFirst { it.district.name.equals(activeDistrict, ignoreCase = true) }
            if (idx == -1) return districts.firstOrNull { !it.district.isCompleted }
            return districts.drop(idx + 1).firstOrNull { !it.district.isCompleted }
                ?: districts.firstOrNull { !it.district.name.equals(activeDistrict, ignoreCase = true) && !it.district.isCompleted }
        }

    val filteredActiveLeads: List<LeadEntity>
        get() = activeDistrictLeads.filter { lead ->
            val matchesStatus = statusFilter == null || lead.status == statusFilter
            val matchesQuery = searchQuery.isBlank() ||
                lead.companyName.contains(searchQuery, ignoreCase = true) ||
                lead.industry.contains(searchQuery, ignoreCase = true) ||
                lead.email.contains(searchQuery, ignoreCase = true) ||
                lead.contactRole.contains(searchQuery, ignoreCase = true) ||
                lead.website.contains(searchQuery, ignoreCase = true) ||
                lead.phone.contains(searchQuery, ignoreCase = true)
            matchesStatus && matchesQuery
        }

    val isAdminRole: Boolean
        get() = currentRole == UserRole.ADVISOR_ADMIN
}

class RiskPulseViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getInstance(application)
    private val districtDao = db.districtDao()
    private val leadDao = db.leadDao()
    private val outreachLogDao = db.outreachLogDao()
    private val replyEventDao = db.replyEventDao()

    private val vault = SecureKeystoreVault(application)
    private val lockManager = AppLockManager(vault)
    private val settingsStore = OutreachSettingsStore(application, vault)
    private val bridgeClient = AppsScriptBridgeClient()
    private val ingestionRepo = RealLeadIngestionRepository(bridgeClient)

    private val _isUnlocked = MutableStateFlow(false)
    private val _isPinConfigured = MutableStateFlow(lockManager.isPinConfigured())
    private val _biometricEnabled = MutableStateFlow(lockManager.isBiometricEnabled())
    private val _currentRole = MutableStateFlow(lockManager.getSavedRole())
    private val _authError = MutableStateFlow<String?>(null)

    private val _runner = MutableStateFlow(RunnerUiState())
    private val _isSyncingLeads = MutableStateFlow(false)
    private val _isSyncingReplies = MutableStateFlow(false)
    private val _isTestingBridge = MutableStateFlow(false)
    private val _bridgeStatus = MutableStateFlow<String?>(null)
    private val _discoveryLogs = MutableStateFlow<List<String>>(emptyList())
    private val _retryQueueDistricts = MutableStateFlow<Set<String>>(emptySet())
    private val _showFallbackDiscoverySheet = MutableStateFlow(false)
    private val _fallbackReasonMessage = MutableStateFlow<String?>(null)
    private val _snackbar = MutableStateFlow<String?>(null)
    private val _statusFilter = MutableStateFlow<LeadStatus?>(null)
    private val _searchQuery = MutableStateFlow("")

    private var runnerJob: Job? = null

    private data class AuthSnapshot(
        val unlocked: Boolean,
        val pinConfigured: Boolean,
        val biometricEnabled: Boolean,
        val role: UserRole,
        val error: String?
    )

    private data class DiscoverySnapshot(
        val logs: List<String>,
        val retryDistricts: Set<String>,
        val showFallback: Boolean,
        val fallbackReason: String?
    )

    private val authFlow = combine(
        _isUnlocked,
        _isPinConfigured,
        _biometricEnabled,
        _currentRole,
        _authError
    ) { unlocked, configured, bio, role, err ->
        AuthSnapshot(unlocked, configured, bio, role, err)
    }

    private val discoveryFlow = combine(
        _discoveryLogs,
        _retryQueueDistricts,
        _showFallbackDiscoverySheet,
        _fallbackReasonMessage
    ) { logs, retry, showFallback, reason ->
        DiscoverySnapshot(logs, retry, showFallback, reason)
    }

    private val opsFlow = combine(
        _runner,
        _isSyncingLeads,
        _isSyncingReplies,
        _isTestingBridge,
        _bridgeStatus,
        _snackbar,
        _statusFilter,
        _searchQuery,
        discoveryFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        OpsSnapshot(
            runner = values[0] as RunnerUiState,
            isSyncingLeads = values[1] as Boolean,
            isSyncingReplies = values[2] as Boolean,
            isTestingBridge = values[3] as Boolean,
            bridgeStatus = values[4] as String?,
            snackbar = values[5] as String?,
            statusFilter = values[6] as LeadStatus?,
            searchQuery = values[7] as String,
            discovery = values[8] as DiscoverySnapshot
        )
    }

    private data class OpsSnapshot(
        val runner: RunnerUiState,
        val isSyncingLeads: Boolean,
        val isSyncingReplies: Boolean,
        val isTestingBridge: Boolean,
        val bridgeStatus: String?,
        val snackbar: String?,
        val statusFilter: LeadStatus?,
        val searchQuery: String,
        val discovery: DiscoverySnapshot
    )

    val uiState: StateFlow<RiskPulseUiState> = combine(
        authFlow,
        districtDao.observeAll(),
        leadDao.observeAll(),
        outreachLogDao.observeRecent(),
        replyEventDao.observeRecent(),
        settingsStore.settingsFlow,
        opsFlow
    ) { values ->
        val auth = values[0] as AuthSnapshot
        @Suppress("UNCHECKED_CAST")
        val districts = values[1] as List<DistrictEntity>
        @Suppress("UNCHECKED_CAST")
        val rawLeads = values[2] as List<LeadEntity>
        @Suppress("UNCHECKED_CAST")
        val rawLogs = values[3] as List<OutreachLogEntity>
        @Suppress("UNCHECKED_CAST")
        val rawReplies = values[4] as List<ReplyEventEntity>
        val settings = values[5] as OutreachSettings
        val ops = values[6] as OpsSnapshot

        // Decrypt PII fields only in memory when session is unlocked
        val leads = if (auth.unlocked) rawLeads.map { decryptLead(it) } else emptyList()
        val logs = if (auth.unlocked) rawLogs.map { decryptLog(it) } else emptyList()
        val replies = if (auth.unlocked) rawReplies.map { decryptReply(it) } else emptyList()

        val groupedByDistrict = leads.groupBy { it.districtName.trim().lowercase() }
        val districtStats = districts.map { d ->
            val list = groupedByDistrict[d.name.trim().lowercase()].orEmpty()
            DistrictStats(
                district = d,
                totalLeads = list.size,
                pendingCount = list.count { it.status == LeadStatus.PENDING },
                sentCount = list.count { it.status == LeadStatus.SENT },
                repliedCount = list.count { it.status == LeadStatus.REPLIED },
                optedOutCount = list.count { it.status == LeadStatus.OPTED_OUT },
                skippedCount = list.count { it.status == LeadStatus.SKIPPED }
            )
        }

        val activeLeads = groupedByDistrict[settings.activeDistrict.trim().lowercase()].orEmpty()

        RiskPulseUiState(
            isUnlocked = auth.unlocked,
            isPinConfigured = auth.pinConfigured,
            biometricEnabled = auth.biometricEnabled,
            currentRole = auth.role,
            authErrorMessage = auth.error,
            districts = districtStats,
            activeDistrict = settings.activeDistrict,
            activeDistrictLeads = activeLeads,
            allLeads = leads,
            outreachLogs = logs,
            replyEvents = replies,
            settings = settings,
            runner = ops.runner,
            isSyncingLeads = ops.isSyncingLeads,
            isSyncingReplies = ops.isSyncingReplies,
            isTestingBridge = ops.isTestingBridge,
            bridgeStatusMessage = ops.bridgeStatus,
            discoveryLogs = ops.discovery.logs,
            retryQueueDistricts = ops.discovery.retryDistricts,
            showFallbackDiscoverySheet = ops.discovery.showFallback,
            fallbackReasonMessage = ops.discovery.fallbackReason,
            snackbarMessage = ops.snackbar,
            statusFilter = ops.statusFilter,
            searchQuery = ops.searchQuery
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = RiskPulseUiState()
    )

    init {
        viewModelScope.launch {
            if (districtDao.getAllOnce().isEmpty()) {
                districtDao.insertAll(AppDatabase.DEFAULT_DISTRICTS)
                settingsStore.setActiveDistrict("Gurugram")
            }
        }
    }

    // --- Authentication & Role Access Control ---

    fun setupInitialPin(pin: String, role: UserRole, enableBiometric: Boolean) {
        lockManager.configurePin(pin).fold(
            onSuccess = {
                lockManager.setBiometricEnabled(enableBiometric)
                lockManager.setSavedRole(role)
                _isPinConfigured.value = true
                _biometricEnabled.value = enableBiometric
                _currentRole.value = role
                _authError.value = null
                _isUnlocked.value = true
            },
            onFailure = { err ->
                _authError.value = err.message ?: "Invalid PIN."
            }
        )
    }

    fun unlockWithPin(pin: String, role: UserRole) {
        when (val res = lockManager.verifyPin(pin)) {
            is PinCheckResult.Success -> {
                lockManager.setSavedRole(role)
                _currentRole.value = role
                _authError.value = null
                _isUnlocked.value = true
            }
            is PinCheckResult.Invalid -> {
                _authError.value = "Incorrect PIN. ${res.remainingAttempts} attempt(s) remaining."
            }
            is PinCheckResult.LockedOut -> {
                _authError.value = "Too many failed attempts. Locked for ${res.secondsRemaining}s."
            }
        }
    }

    fun triggerBiometricUnlock(context: Context, role: UserRole) {
        lockManager.promptBiometric(
            context = context,
            title = "Unlock RiskPulse",
            subtitle = "Authenticate as ${role.label}",
            onSuccess = {
                lockManager.setSavedRole(role)
                _currentRole.value = role
                _authError.value = null
                _isUnlocked.value = true
            },
            onError = { msg ->
                _authError.value = msg
            }
        )
    }

    fun elevateToAdminWithPin(pin: String, onGranted: () -> Unit) {
        when (val res = lockManager.verifyPin(pin)) {
            is PinCheckResult.Success -> {
                _currentRole.value = UserRole.ADVISOR_ADMIN
                lockManager.setSavedRole(UserRole.ADVISOR_ADMIN)
                _snackbar.value = "Elevated to Advisor Admin."
                onGranted()
            }
            is PinCheckResult.Invalid -> {
                _snackbar.value = "Invalid PIN (${res.remainingAttempts} left)."
            }
            is PinCheckResult.LockedOut -> {
                _snackbar.value = "Locked for ${res.secondsRemaining}s."
            }
        }
    }

    fun switchToFieldRepRole() {
        _currentRole.value = UserRole.FIELD_REP
        lockManager.setSavedRole(UserRole.FIELD_REP)
        _snackbar.value = "Switched to Field Rep mode (Settings & Exports locked)."
    }

    fun lockApp() {
        stopBatchRunner()
        _isUnlocked.value = false
        _authError.value = null
    }

    fun changeAccessPin(currentPin: String, newPin: String): Boolean {
        if (!uiState.value.isAdminRole) {
            _snackbar.value = "Advisor Admin access required to change PIN."
            return false
        }
        return when (lockManager.verifyPin(currentPin)) {
            is PinCheckResult.Success -> {
                lockManager.configurePin(newPin).fold(
                    onSuccess = {
                        _snackbar.value = "Security PIN updated."
                        true
                    },
                    onFailure = { err ->
                        _snackbar.value = err.message ?: "Invalid new PIN."
                        false
                    }
                )
            }
            is PinCheckResult.Invalid -> {
                _snackbar.value = "Current PIN is incorrect."
                false
            }
            is PinCheckResult.LockedOut -> {
                _snackbar.value = "Too many attempts; wait before retrying."
                false
            }
        }
    }

    fun canUseBiometric(context: Context): Boolean = lockManager.canUseBiometric(context)

    fun clearSnackbar() {
        _snackbar.value = null
    }

    fun setStatusFilter(status: LeadStatus?) {
        _statusFilter.value = status
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    // --- Real Lead Discovery & Ingestion (Apps Script Search, Snippet Extractor, Sheet Sync, CSV, Manual) ---

    private fun appendDiscoveryLog(message: String) {
        _discoveryLogs.value = (_discoveryLogs.value + message).takeLast(8)
    }

    fun openFallbackDiscoverySheet(reason: String? = null) {
        _fallbackReasonMessage.value = reason
        _showFallbackDiscoverySheet.value = true
    }

    fun dismissFallbackDiscoverySheet() {
        _showFallbackDiscoverySheet.value = false
    }

    fun generateAndStageBridgeToken(): String {
        val current = uiState.value.settings
        val existing = current.bridgeBearerToken.trim()
        if (existing.length >= 12) return existing
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
        val rng = java.security.SecureRandom()
        val generated = (1..28).map { chars[rng.nextInt(chars.length)] }.joinToString("")
        if (uiState.value.isAdminRole) {
            settingsStore.setBridgeCredentials(
                appsScriptUrl = current.appsScriptUrl,
                bearerToken = generated,
                googleSheetUrl = current.googleSheetUrl
            )
            _bridgeStatus.value = "Generated & saved secret Bearer Token to Keystore vault."
        }
        return generated
    }

    fun findLeadsForActiveDistrict() {
        val state = uiState.value
        val active = state.activeDistrict
        if (_isSyncingLeads.value) return

        appendDiscoveryLog("Searching $active factories, industrial estates & offices...")
        if (!state.settings.isBridgeConfigured) {
            _retryQueueDistricts.value = _retryQueueDistricts.value + active
            appendDiscoveryLog("Bridge not linked yet — $active queued; opened 1-Click Script + Snippet Extractor.")
            openFallbackDiscoverySheet(
                "Connect your 1-Click Apps Script Search Bridge once to auto-crawl $active, or paste search results/URLs below to extract real leads immediately."
            )
            return
        }

        viewModelScope.launch {
            _isSyncingLeads.value = true
            try {
                val existingHashes = leadDao.getAllEmailHashes().toSet()
                val res = ingestionRepo.discoverLeadsViaBridge(
                    district = active,
                    appsScriptUrl = state.settings.appsScriptUrl,
                    bearerToken = state.settings.bridgeBearerToken,
                    existingEmailHashes = existingHashes
                )
                res.fold(
                    onSuccess = { outcome ->
                        _retryQueueDistricts.value = _retryQueueDistricts.value - active
                        if (outcome.leads.isNotEmpty()) {
                            leadDao.insertAll(outcome.leads.map { encryptLead(it) })
                            districtDao.setCompleted(active, false)
                        }
                        val remaining = (state.activeDistrictStats?.pendingCount ?: 0) + outcome.leads.size
                        appendDiscoveryLog("Found ${outcome.leads.size} new verified lead(s) (${outcome.skippedDuplicates} duplicates skipped)")
                        appendDiscoveryLog("Remaining in $active: $remaining")
                        if (outcome.leads.isEmpty() && outcome.skippedDuplicates == 0) {
                            openFallbackDiscoverySheet(
                                "Live web search returned 0 new public emails for $active right now. Paste search snippets/URLs below or sync your Google Sheet."
                            )
                        } else {
                            _snackbar.value = "Found ${outcome.leads.size} new verified lead(s) in $active."
                        }
                    },
                    onFailure = { err ->
                        val reason = err.message ?: "Live search temporarily unavailable."
                        _retryQueueDistricts.value = _retryQueueDistricts.value + active
                        appendDiscoveryLog("Paused ($reason) — $active saved in Retry Queue.")
                        openFallbackDiscoverySheet(
                            "$reason $active is queued for retry — paste search snippets/URLs below or tap Retry anytime."
                        )
                    }
                )
            } finally {
                _isSyncingLeads.value = false
            }
        }
    }

    fun retryPendingDistrictSearch(districtName: String = uiState.value.activeDistrict) {
        val active = uiState.value.activeDistrict
        if (!districtName.equals(active, ignoreCase = true)) {
            val pendingInActive = uiState.value.activeDistrictStats?.pendingCount ?: 0
            if (pendingInActive > 0) {
                _snackbar.value = "Finish $pendingInActive pending lead(s) in $active before retrying $districtName."
                return
            }
            viewModelScope.launch {
                settingsStore.setActiveDistrict(districtName)
                findLeadsForActiveDistrict()
            }
        } else {
            findLeadsForActiveDistrict()
        }
    }

    fun extractAndImportFromSnippet(rawText: String) {
        val active = uiState.value.activeDistrict
        if (rawText.isBlank()) {
            _snackbar.value = "Paste Google Search/Maps snippets, URLs, or directory text first."
            return
        }
        viewModelScope.launch {
            val existingHashes = leadDao.getAllEmailHashes().toSet()
            val outcome = RealLeadIngestionRepository.extractLeadsFromSnippetOrUrls(
                rawText = rawText,
                activeDistrict = active,
                existingEmailHashes = existingHashes
            )
            if (outcome.leads.isNotEmpty()) {
                leadDao.insertAll(outcome.leads.map { encryptLead(it) })
                districtDao.setCompleted(active, false)
                _retryQueueDistricts.value = _retryQueueDistricts.value - active
                _showFallbackDiscoverySheet.value = false
            }
            val remaining = (uiState.value.activeDistrictStats?.pendingCount ?: 0) + outcome.leads.size
            appendDiscoveryLog(
                "Snippet Extractor: +${outcome.leads.size} verified lead(s), ${outcome.skippedDuplicates} duplicates skipped · Remaining in $active: $remaining"
            )
            _snackbar.value = if (outcome.leads.isNotEmpty()) {
                "Extracted ${outcome.leads.size} verified lead(s) for $active (${outcome.skippedDuplicates} duplicates skipped)."
            } else {
                "No new valid corporate emails found in pasted text (${outcome.skippedDuplicates} duplicates, ${outcome.invalidRows} invalid)."
            }
        }
    }

    fun syncLeadsFromGoogleSheet() {
        val state = uiState.value
        val active = state.activeDistrict
        if (_isSyncingLeads.value) return
        viewModelScope.launch {
            _isSyncingLeads.value = true
            appendDiscoveryLog("Syncing Google Sheet for $active...")
            try {
                val existingHashes = leadDao.getAllEmailHashes().toSet()
                val res = ingestionRepo.syncLeadsFromGoogleSheet(
                    district = active,
                    appsScriptUrl = state.settings.appsScriptUrl,
                    bearerToken = state.settings.bridgeBearerToken,
                    sheetCsvUrl = state.settings.googleSheetUrl,
                    existingEmailHashes = existingHashes
                )
                res.fold(
                    onSuccess = { outcome ->
                        if (outcome.leads.isEmpty()) {
                            appendDiscoveryLog("Sheet sync (${outcome.sourceLabel}): 0 new leads in $active")
                            _snackbar.value = "Sheet sync (${outcome.sourceLabel}): 0 new leads for $active (${outcome.skippedDuplicates} duplicates skipped)."
                        } else {
                            leadDao.insertAll(outcome.leads.map { encryptLead(it) })
                            districtDao.setCompleted(active, false)
                            val remaining = (state.activeDistrictStats?.pendingCount ?: 0) + outcome.leads.size
                            appendDiscoveryLog("Found ${outcome.leads.size} verified lead(s) from ${outcome.sourceLabel} · Remaining in $active: $remaining")
                            _snackbar.value = "Synced ${outcome.leads.size} verified lead(s) for $active (${outcome.skippedDuplicates} duplicates skipped)."
                        }
                    },
                    onFailure = { err ->
                        val msg = err.message ?: "Configure a Google Sheet CSV URL or Apps Script Bridge in Settings."
                        appendDiscoveryLog("Sheet sync paused: $msg")
                        _snackbar.value = msg
                    }
                )
            } finally {
                _isSyncingLeads.value = false
            }
        }
    }

    fun addManualLead(
        companyName: String,
        industry: String,
        contactRole: String,
        email: String,
        districtName: String = uiState.value.activeDistrict,
        website: String = "",
        phone: String = ""
    ) {
        viewModelScope.launch {
            val existingHashes = leadDao.getAllEmailHashes().toSet()
            val res = ingestionRepo.buildValidatedManualLead(
                companyName = companyName,
                districtName = districtName,
                industry = industry,
                contactRole = contactRole,
                email = email,
                website = website,
                phone = phone,
                existingEmailHashes = existingHashes
            )
            res.fold(
                onSuccess = { lead ->
                    ensureDistrictExists(lead.districtName)
                    leadDao.insert(encryptLead(lead))
                    districtDao.setCompleted(lead.districtName, false)
                    appendDiscoveryLog("Added ${lead.companyName} manually to ${lead.districtName}.")
                    _snackbar.value = "Added ${lead.companyName} to ${lead.districtName}."
                },
                onFailure = { err ->
                    _snackbar.value = err.message ?: "Invalid lead details."
                }
            )
        }
    }

    fun importCsvText(csvText: String) {
        viewModelScope.launch {
            val existingHashes = leadDao.getAllEmailHashes().toSet()
            val outcome = BackupExportManager.parseLeadsFromCsv(
                csvText = csvText,
                fallbackDistrict = uiState.value.activeDistrict,
                existingEmailHashes = existingHashes
            )
            outcome.newDistricts.forEach { ensureDistrictExists(it) }
            if (outcome.newLeads.isNotEmpty()) {
                leadDao.insertAll(outcome.newLeads.map { encryptLead(it) })
            }
            _snackbar.value = "CSV import: added ${outcome.newLeads.size} lead(s), skipped ${outcome.skippedDuplicates} duplicate(s), blocked ${outcome.invalidRows} invalid row(s)."
        }
    }

    fun addDistricts(rawInput: String, defaultRegion: String = "Pan-India") {
        val names = rawInput.split(",", "\n", ";")
            .map { InputSanitizer.sanitizeText(it, 60) }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        if (names.isEmpty()) {
            _snackbar.value = "Enter at least one Indian district name."
            return
        }
        val cleanRegion = InputSanitizer.sanitizeText(defaultRegion, 60).ifEmpty { "Pan-India" }
        viewModelScope.launch {
            val existing = districtDao.getAllOnce().map { it.name.lowercase() }.toSet()
            var nextSort = (districtDao.getMaxSortOrder() ?: -1) + 1
            val toInsert = mutableListOf<DistrictEntity>()
            for (name in names) {
                if (name.lowercase() !in existing) {
                    toInsert.add(
                        DistrictEntity(
                            name = name,
                            stateOrRegion = cleanRegion,
                            sortOrder = nextSort++
                        )
                    )
                }
            }
            if (toInsert.isEmpty()) {
                _snackbar.value = "All entered districts are already in your Pan-India queue."
            } else {
                districtDao.insertAll(toInsert)
                _snackbar.value = "Added ${toInsert.size} district(s) to queue."
            }
        }
    }

    fun selectDistrict(targetName: String) {
        val state = uiState.value
        if (targetName.equals(state.activeDistrict, ignoreCase = true)) return
        val currentStats = state.activeDistrictStats
        if (currentStats != null && currentStats.pendingCount > 0) {
            _snackbar.value = "Locked: Email or skip all ${currentStats.pendingCount} pending lead(s) in ${state.activeDistrict} before switching to $targetName."
            return
        }
        viewModelScope.launch {
            if (currentStats != null && currentStats.totalLeads > 0) {
                districtDao.setCompleted(state.activeDistrict, true)
            }
            settingsStore.setActiveDistrict(targetName)
            _statusFilter.value = null
            _snackbar.value = "Active District switched to $targetName."
        }
    }

    fun advanceToNextDistrict() {
        val state = uiState.value
        val currentStats = state.activeDistrictStats
        if (currentStats == null || currentStats.totalLeads == 0) {
            _snackbar.value = "Sync or add at least 1 lead in ${state.activeDistrict} first."
            return
        }
        if (currentStats.pendingCount > 0) {
            _snackbar.value = "${currentStats.pendingCount} pending lead(s) remain in ${state.activeDistrict}. Email or skip them first."
            return
        }
        val next = state.nextDistrictInQueue
        if (next == null) {
            viewModelScope.launch {
                districtDao.setCompleted(state.activeDistrict, true)
                _snackbar.value = "All districts in queue cleared! Add more Pan-India districts anytime."
            }
            return
        }
        viewModelScope.launch {
            districtDao.setCompleted(state.activeDistrict, true)
            settingsStore.setActiveDistrict(next.district.name)
            _statusFilter.value = null
            _snackbar.value = "${state.activeDistrict} completed! Now working on ${next.district.name}."
        }
    }

    fun updateLeadStatus(lead: LeadEntity, newStatus: LeadStatus) {
        viewModelScope.launch {
            leadDao.updateStatus(lead.id, newStatus)
            _snackbar.value = "${lead.companyName} marked as ${newStatus.label}."
        }
    }

    fun deleteLead(lead: LeadEntity) {
        viewModelScope.launch {
            leadDao.deleteById(lead.id)
            _snackbar.value = "Removed ${lead.companyName}."
        }
    }

    fun skipAllPendingInActiveDistrict() {
        val pending = uiState.value.activeDistrictLeads.filter { it.status == LeadStatus.PENDING }
        if (pending.isEmpty()) return
        viewModelScope.launch {
            pending.forEach { leadDao.updateStatus(it.id, LeadStatus.SKIPPED) }
            _snackbar.value = "Marked ${pending.size} pending lead(s) as Skipped."
        }
    }

    fun setSubjectMode(mode: SubjectSelectionMode) {
        viewModelScope.launch { settingsStore.setSubjectMode(mode) }
    }

    fun setDelaySeconds(seconds: Int) {
        viewModelScope.launch { settingsStore.setDelaySeconds(seconds) }
    }

    fun setDailyCap(cap: Int) {
        viewModelScope.launch { settingsStore.setDailyCap(cap) }
    }

    fun saveBridgeCredentials(appsScriptUrl: String, bearerToken: String, googleSheetUrl: String) {
        if (!uiState.value.isAdminRole) {
            _snackbar.value = "Advisor Admin access required to modify bridge settings."
            return
        }
        if (appsScriptUrl.isNotBlank()) {
            val check = InputSanitizer.validateBridgeUrl(appsScriptUrl)
            if (check.isFailure) {
                _bridgeStatus.value = check.exceptionOrNull()?.message
                return
            }
        }
        if (googleSheetUrl.isNotBlank()) {
            val sheetCheck = InputSanitizer.validateSheetSyncUrl(googleSheetUrl)
            if (sheetCheck.isFailure) {
                _bridgeStatus.value = sheetCheck.exceptionOrNull()?.message
                return
            }
        }
        settingsStore.setBridgeCredentials(appsScriptUrl, bearerToken, googleSheetUrl)
        _bridgeStatus.value = "Credentials saved to Keystore-encrypted vault."
        _snackbar.value = "Bridge settings saved securely."
    }

    fun testAppsScriptBridge(urlOverride: String, tokenOverride: String) {
        if (!uiState.value.isAdminRole) {
            _snackbar.value = "Advisor Admin access required."
            return
        }
        viewModelScope.launch {
            _isTestingBridge.value = true
            val result = bridgeClient.ping(urlOverride, tokenOverride)
            _isTestingBridge.value = false
            if (result.ok) {
                val acct = result.accountEmail ?: "Connected Gmail"
                _bridgeStatus.value = "Verified ($acct) — TLS + Bearer Auth active."
                _snackbar.value = "Gmail Bridge verified!"
            } else {
                _bridgeStatus.value = "Bridge check failed: ${result.error}"
            }
        }
    }

    fun markSingleLeadSentManually(
        lead: LeadEntity,
        variant: SubjectVariant,
        channel: String
    ) {
        if (lead.status == LeadStatus.OPTED_OUT) {
            _snackbar.value = "Blocked: ${lead.companyName} opted out."
            return
        }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val subject = EmailTemplates.renderSubject(lead.companyName, variant)
            leadDao.markEmailed(
                leadId = lead.id,
                status = LeadStatus.SENT,
                variant = variant.label,
                emailedAt = now
            )
            outreachLogDao.insert(
                encryptLog(
                    OutreachLogEntity(
                        leadId = lead.id,
                        companyName = lead.companyName,
                        email = lead.email,
                        districtName = lead.districtName,
                        subjectUsed = subject,
                        channel = channel,
                        result = "Sent",
                        timestamp = now
                    )
                )
            )
            settingsStore.incrementSentTodayAndCursor()
            _snackbar.value = "Logged outreach to ${lead.companyName} (${variant.label})."
        }
    }

    fun startBatchRunner(allowLocalAssist: Boolean) {
        if (_runner.value.isRunning) return
        val state = uiState.value
        val pendingLeads = state.activeDistrictLeads.filter { it.status == LeadStatus.PENDING }
        if (pendingLeads.isEmpty()) {
            _snackbar.value = "No pending leads in ${state.activeDistrict}."
            return
        }
        val settings = state.settings
        val remainingDailyAllowance = (settings.dailyCap - settings.sentTodayCount).coerceAtLeast(0)
        if (remainingDailyAllowance == 0) {
            _snackbar.value = "Daily cap (${settings.dailyCap}) reached for today."
            return
        }

        val hasBridge = settings.isBridgeConfigured
        if (!hasBridge && !allowLocalAssist) {
            _snackbar.value = "Configure Gmail Bridge credentials or use Queue Assist."
            return
        }

        val batch = pendingLeads.take(remainingDailyAllowance)
        val modeLabel = if (hasBridge) "Live TLS Gmail Bridge" else "Queue Assist Mode"

        runnerJob = viewModelScope.launch {
            var processed = 0
            try {
                for ((index, lead) in batch.withIndex()) {
                    val rawLead = leadDao.findById(lead.id) ?: continue
                    if (rawLead.status != LeadStatus.PENDING) continue
                    val latestLead = decryptLead(rawLead)

                    val currentSettings = settingsStore.getCurrent()
                    val variant = EmailTemplates.selectVariant(
                        mode = currentSettings.subjectMode,
                        rotationIndex = currentSettings.subjectRotationCursor
                    )
                    val subject = EmailTemplates.renderSubject(latestLead.companyName, variant)
                    val body = EmailTemplates.renderBody(latestLead.companyName)

                    _runner.value = RunnerUiState(
                        isRunning = true,
                        currentLeadName = latestLead.companyName,
                        currentLeadEmail = latestLead.email,
                        countdownSeconds = 0,
                        processedInRun = processed,
                        totalInRun = batch.size,
                        modeLabel = modeLabel
                    )

                    val now = System.currentTimeMillis()
                    if (hasBridge) {
                        val sendRes = bridgeClient.sendEmail(
                            webhookUrl = currentSettings.appsScriptUrl,
                            bearerToken = currentSettings.bridgeBearerToken,
                            to = latestLead.email,
                            subject = subject,
                            body = body,
                            companyName = latestLead.companyName,
                            district = latestLead.districtName
                        )
                        if (sendRes.ok) {
                            leadDao.markEmailed(latestLead.id, LeadStatus.SENT, variant.label, now)
                            outreachLogDao.insert(
                                encryptLog(
                                    OutreachLogEntity(
                                        leadId = latestLead.id,
                                        companyName = latestLead.companyName,
                                        email = latestLead.email,
                                        districtName = latestLead.districtName,
                                        subjectUsed = subject,
                                        channel = "Apps Script Gmail",
                                        result = "Sent",
                                        timestamp = now
                                    )
                                )
                            )
                            settingsStore.incrementSentTodayAndCursor()
                        } else {
                            outreachLogDao.insert(
                                encryptLog(
                                    OutreachLogEntity(
                                        leadId = latestLead.id,
                                        companyName = latestLead.companyName,
                                        email = latestLead.email,
                                        districtName = latestLead.districtName,
                                        subjectUsed = subject,
                                        channel = "Apps Script Gmail",
                                        result = "Failed: ${sendRes.error ?: "Error"}",
                                        timestamp = now
                                    )
                                )
                            )
                            _snackbar.value = "Send failed for ${latestLead.companyName}: ${sendRes.error}"
                        }
                    } else {
                        leadDao.markEmailed(latestLead.id, LeadStatus.SENT, variant.label, now)
                        outreachLogDao.insert(
                            encryptLog(
                                OutreachLogEntity(
                                    leadId = latestLead.id,
                                    companyName = latestLead.companyName,
                                    email = latestLead.email,
                                    districtName = latestLead.districtName,
                                    subjectUsed = subject,
                                    channel = "Queue Assist",
                                    result = "Marked Sent",
                                    timestamp = now
                                )
                            )
                        )
                        settingsStore.incrementSentTodayAndCursor()
                    }

                    processed++
                    if (index < batch.lastIndex) {
                        val waitSec = currentSettings.delaySeconds
                        for (secLeft in waitSec downTo 1) {
                            _runner.value = RunnerUiState(
                                isRunning = true,
                                currentLeadName = latestLead.companyName,
                                currentLeadEmail = latestLead.email,
                                countdownSeconds = secLeft,
                                processedInRun = processed,
                                totalInRun = batch.size,
                                modeLabel = modeLabel
                            )
                            delay(1000L)
                        }
                    }
                }
                _snackbar.value = "Batch complete: processed $processed lead(s) in ${state.activeDistrict}."
            } catch (e: CancellationException) {
                _snackbar.value = "Batch runner paused ($processed sent)."
                throw e
            } finally {
                _runner.value = RunnerUiState()
            }
        }
    }

    fun stopBatchRunner() {
        runnerJob?.cancel()
        runnerJob = null
        _runner.value = RunnerUiState()
    }

    fun recordIncomingReply(emailInput: String, replyText: String, source: String = "Manual Sync / Paste") {
        val cleanEmail = InputSanitizer.sanitizeEmail(emailInput)
        val cleanReply = InputSanitizer.sanitizeText(replyText, 280)
        if (cleanEmail == null || cleanReply.isEmpty()) {
            _snackbar.value = "Enter a valid lead email and reply message."
            return
        }
        viewModelScope.launch {
            val hash = KeystoreCryptoManager.blindIndexEmail(cleanEmail)
            val rawLead = leadDao.findByEmailHash(hash)
            if (rawLead == null) {
                _snackbar.value = "No lead found matching $cleanEmail."
                return@launch
            }
            val lead = decryptLead(rawLead)
            val isOptOut = EmailTemplates.isOptOutReply(cleanReply)
            val newStatus = if (isOptOut) LeadStatus.OPTED_OUT else LeadStatus.REPLIED
            val now = System.currentTimeMillis()
            leadDao.markReplyByEmailHash(
                emailHash = hash,
                status = newStatus,
                encryptedSnippet = KeystoreCryptoManager.encryptLocal(cleanReply),
                repliedAt = now
            )
            replyEventDao.insert(
                encryptReply(
                    ReplyEventEntity(
                        leadEmail = cleanEmail,
                        leadEmailHash = hash,
                        companyName = lead.companyName,
                        replyText = cleanReply,
                        detectedOptOut = isOptOut,
                        source = source,
                        timestamp = now
                    )
                )
            )
            _snackbar.value = if (isOptOut) {
                "${lead.companyName} replied 'No' -> Marked Opted-Out (follow-ups stopped)."
            } else {
                "${lead.companyName} marked as Replied!"
            }
        }
    }

    fun syncRepliesFromBridge() {
        val settings = uiState.value.settings
        if (!settings.isBridgeConfigured) {
            _snackbar.value = "Configure Gmail Bridge URL & Bearer Token in Settings first."
            return
        }
        val sentEmails = uiState.value.allLeads
            .filter { it.status == LeadStatus.SENT || it.status == LeadStatus.REPLIED }
            .map { it.email }
        if (sentEmails.isEmpty()) {
            _snackbar.value = "No emailed leads to check replies for yet."
            return
        }
        viewModelScope.launch {
            _isSyncingReplies.value = true
            val res = bridgeClient.checkReplies(settings.appsScriptUrl, settings.bridgeBearerToken, sentEmails)
            _isSyncingReplies.value = false
            if (!res.ok) {
                _snackbar.value = "Reply sync error: ${res.error}"
                return@launch
            }
            var updated = 0
            for (r in res.replies) {
                val hash = KeystoreCryptoManager.blindIndexEmail(r.email)
                val rawLead = leadDao.findByEmailHash(hash) ?: continue
                val lead = decryptLead(rawLead)
                val isOptOut = EmailTemplates.isOptOutReply(r.snippet)
                val targetStatus = if (isOptOut) LeadStatus.OPTED_OUT else LeadStatus.REPLIED
                if (lead.status != targetStatus || lead.lastReplySnippet != r.snippet.take(240)) {
                    leadDao.markReplyByEmailHash(
                        emailHash = hash,
                        status = targetStatus,
                        encryptedSnippet = KeystoreCryptoManager.encryptLocal(r.snippet.take(240)),
                        repliedAt = r.receivedAt
                    )
                    replyEventDao.insert(
                        encryptReply(
                            ReplyEventEntity(
                                leadEmail = r.email,
                                leadEmailHash = hash,
                                companyName = lead.companyName,
                                replyText = r.snippet,
                                detectedOptOut = isOptOut,
                                source = "Gmail Bridge",
                                timestamp = r.receivedAt
                            )
                        )
                    )
                    updated++
                }
            }
            _snackbar.value = if (updated == 0) {
                "Inbox checked — no new lead replies found."
            } else {
                "Synced $updated new reply event(s) from Gmail."
            }
        }
    }

    suspend fun buildCsvExport(): String {
        if (!uiState.value.isAdminRole) return ""
        val leads = leadDao.getAllOnce().map { decryptLead(it) }
        return BackupExportManager.exportLeadsToCsv(leads)
    }

    suspend fun buildEncryptedJsonBackup(passphrase: String): String {
        if (!uiState.value.isAdminRole) return ""
        val payload = FullBackupPayload(
            districts = districtDao.getAllOnce(),
            leads = leadDao.getAllOnce().map { decryptLead(it) },
            outreachLogs = outreachLogDao.getAllOnce().map { decryptLog(it) },
            replyEvents = replyEventDao.getAllOnce().map { decryptReply(it) },
            settings = settingsStore.getCurrent()
        )
        return BackupExportManager.exportEncryptedJsonBackup(payload, passphrase)
    }

    fun restoreFromJson(rawJson: String, passphrase: String?, replaceExisting: Boolean = true) {
        if (!uiState.value.isAdminRole) {
            _snackbar.value = "Advisor Admin access required to restore backups."
            return
        }
        viewModelScope.launch {
            val parsed = BackupExportManager.parseBackupOrLeadsJson(
                rawInput = rawJson,
                fallbackDistrict = uiState.value.activeDistrict,
                passphrase = passphrase
            )
            parsed.fold(
                onSuccess = { payload ->
                    if (replaceExisting && payload.districts.isNotEmpty()) {
                        districtDao.deleteAll()
                        leadDao.deleteAll()
                        outreachLogDao.deleteAll()
                        replyEventDao.deleteAll()
                        districtDao.insertAll(payload.districts)
                        leadDao.insertAll(payload.leads.map { encryptLead(it) })
                        outreachLogDao.insertAll(payload.outreachLogs.map { encryptLog(it) })
                        replyEventDao.insertAll(payload.replyEvents.map { encryptReply(it) })
                        settingsStore.restoreNonSecretPreferences(payload.settings)
                        _snackbar.value = "Encrypted backup restored: ${payload.leads.size} leads across ${payload.districts.size} districts."
                    } else {
                        val existingHashes = leadDao.getAllEmailHashes().toSet()
                        val uniqueNew = payload.leads.filter { it.emailHash !in existingHashes }
                        uniqueNew.map { it.districtName }.distinct().forEach { ensureDistrictExists(it) }
                        leadDao.insertAll(uniqueNew.map { encryptLead(it) })
                        _snackbar.value = "JSON import: added ${uniqueNew.size} new lead(s)."
                    }
                },
                onFailure = { err ->
                    _snackbar.value = err.message ?: "Invalid or locked JSON backup."
                }
            )
        }
    }

    private suspend fun ensureDistrictExists(name: String) {
        val clean = InputSanitizer.sanitizeText(name, 60)
        if (clean.isEmpty()) return
        val existing = districtDao.getAllOnce()
        if (existing.none { it.name.equals(clean, ignoreCase = true) }) {
            val nextSort = (districtDao.getMaxSortOrder() ?: -1) + 1
            districtDao.insert(
                DistrictEntity(
                    name = clean,
                    stateOrRegion = "Pan-India",
                    sortOrder = nextSort
                )
            )
        }
    }

    private fun encryptLead(lead: LeadEntity): LeadEntity {
        val plainEmail = KeystoreCryptoManager.decryptLocal(lead.email)
        val plainWebsite = KeystoreCryptoManager.decryptLocal(lead.website)
        val plainSourceUrl = KeystoreCryptoManager.decryptLocal(lead.sourceUrl)
        val plainPhone = KeystoreCryptoManager.decryptLocal(lead.phone)
        return lead.copy(
            email = KeystoreCryptoManager.encryptLocal(plainEmail),
            emailHash = KeystoreCryptoManager.blindIndexEmail(plainEmail),
            website = KeystoreCryptoManager.encryptLocal(plainWebsite),
            sourceUrl = KeystoreCryptoManager.encryptLocal(plainSourceUrl),
            phone = KeystoreCryptoManager.encryptLocal(plainPhone),
            lastReplySnippet = lead.lastReplySnippet?.let {
                KeystoreCryptoManager.encryptLocal(KeystoreCryptoManager.decryptLocal(it))
            }
        )
    }

    private fun decryptLead(lead: LeadEntity): LeadEntity = lead.copy(
        email = KeystoreCryptoManager.decryptLocal(lead.email),
        website = KeystoreCryptoManager.decryptLocal(lead.website),
        sourceUrl = KeystoreCryptoManager.decryptLocal(lead.sourceUrl),
        phone = KeystoreCryptoManager.decryptLocal(lead.phone),
        lastReplySnippet = lead.lastReplySnippet?.let { KeystoreCryptoManager.decryptLocal(it) }
    )

    private fun encryptLog(log: OutreachLogEntity): OutreachLogEntity = log.copy(
        email = KeystoreCryptoManager.encryptLocal(KeystoreCryptoManager.decryptLocal(log.email))
    )

    private fun decryptLog(log: OutreachLogEntity): OutreachLogEntity = log.copy(
        email = KeystoreCryptoManager.decryptLocal(log.email)
    )

    private fun encryptReply(ev: ReplyEventEntity): ReplyEventEntity {
        val plainEmail = KeystoreCryptoManager.decryptLocal(ev.leadEmail)
        val plainText = KeystoreCryptoManager.decryptLocal(ev.replyText)
        return ev.copy(
            leadEmail = KeystoreCryptoManager.encryptLocal(plainEmail),
            leadEmailHash = KeystoreCryptoManager.blindIndexEmail(plainEmail),
            replyText = KeystoreCryptoManager.encryptLocal(plainText)
        )
    }

    private fun decryptReply(ev: ReplyEventEntity): ReplyEventEntity = ev.copy(
        leadEmail = KeystoreCryptoManager.decryptLocal(ev.leadEmail),
        replyText = KeystoreCryptoManager.decryptLocal(ev.replyText)
    )
}
