package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.SubjectSelectionMode
import com.example.security.SecureKeystoreVault
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.outreachDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "riskpulse_ui_prefs"
)

data class OutreachSettings(
    val activeDistrict: String = "Gurugram",
    val appsScriptUrl: String = "",
    val bridgeBearerToken: String = "",
    val googleSheetUrl: String = "",
    val subjectMode: SubjectSelectionMode = SubjectSelectionMode.ROTATE,
    val delaySeconds: Int = 4,
    val dailyCap: Int = 40,
    val sentTodayCount: Int = 0,
    val sentTodayDate: String = todayDateKey(),
    val subjectRotationCursor: Int = 0
) {
    val isBridgeConfigured: Boolean
        get() = appsScriptUrl.startsWith("https://") && bridgeBearerToken.length >= 12

    companion object {
        fun todayDateKey(): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }
}

/**
 * Isolates sensitive credentials (Apps Script URL, Bearer Secret Token, Google Sheet URL)
 * in Android Keystore-encrypted SecureKeystoreVault while keeping non-sensitive UI counters in DataStore.
 */
class OutreachSettingsStore(
    private val context: Context,
    private val vault: SecureKeystoreVault
) {
    private object Keys {
        val ACTIVE_DISTRICT = stringPreferencesKey("active_district")
        val SUBJECT_MODE = stringPreferencesKey("subject_mode")
        val DELAY_SECONDS = intPreferencesKey("delay_seconds")
        val DAILY_CAP = intPreferencesKey("daily_cap")
        val SENT_TODAY_COUNT = intPreferencesKey("sent_today_count")
        val SENT_TODAY_DATE = stringPreferencesKey("sent_today_date")
        val ROTATION_CURSOR = intPreferencesKey("rotation_cursor")
    }

    private data class VaultSecretsSnapshot(
        val appsScriptUrl: String,
        val bearerToken: String,
        val googleSheetUrl: String
    )

    private val vaultSecretsFlow = MutableStateFlow(readSecretsSnapshot())

    private fun readSecretsSnapshot(): VaultSecretsSnapshot = VaultSecretsSnapshot(
        appsScriptUrl = vault.getSecret(SecureKeystoreVault.KEY_APPS_SCRIPT_URL),
        bearerToken = vault.getSecret(SecureKeystoreVault.KEY_BRIDGE_BEARER_TOKEN),
        googleSheetUrl = vault.getSecret(SecureKeystoreVault.KEY_GOOGLE_SHEET_URL)
    )

    val settingsFlow: Flow<OutreachSettings> = combine(
        context.outreachDataStore.data,
        vaultSecretsFlow
    ) { prefs, secrets ->
        val today = OutreachSettings.todayDateKey()
        val storedDate = prefs[Keys.SENT_TODAY_DATE] ?: today
        val sentToday = if (storedDate == today) (prefs[Keys.SENT_TODAY_COUNT] ?: 0) else 0
        OutreachSettings(
            activeDistrict = prefs[Keys.ACTIVE_DISTRICT] ?: "Gurugram",
            appsScriptUrl = secrets.appsScriptUrl,
            bridgeBearerToken = secrets.bearerToken,
            googleSheetUrl = secrets.googleSheetUrl,
            subjectMode = SubjectSelectionMode.fromKey(prefs[Keys.SUBJECT_MODE] ?: "ROTATE"),
            delaySeconds = (prefs[Keys.DELAY_SECONDS] ?: 4).coerceIn(2, 30),
            dailyCap = (prefs[Keys.DAILY_CAP] ?: 40).coerceIn(5, 200),
            sentTodayCount = sentToday,
            sentTodayDate = today,
            subjectRotationCursor = prefs[Keys.ROTATION_CURSOR] ?: 0
        )
    }

    suspend fun getCurrent(): OutreachSettings = settingsFlow.first()

    suspend fun setActiveDistrict(district: String) {
        context.outreachDataStore.edit { it[Keys.ACTIVE_DISTRICT] = district }
    }

    fun setBridgeCredentials(appsScriptUrl: String, bearerToken: String, googleSheetUrl: String) {
        vault.putSecret(SecureKeystoreVault.KEY_APPS_SCRIPT_URL, appsScriptUrl)
        vault.putSecret(SecureKeystoreVault.KEY_BRIDGE_BEARER_TOKEN, bearerToken)
        vault.putSecret(SecureKeystoreVault.KEY_GOOGLE_SHEET_URL, googleSheetUrl)
        vaultSecretsFlow.value = readSecretsSnapshot()
    }

    suspend fun setSubjectMode(mode: SubjectSelectionMode) {
        context.outreachDataStore.edit { it[Keys.SUBJECT_MODE] = mode.key }
    }

    suspend fun setDelaySeconds(seconds: Int) {
        context.outreachDataStore.edit { it[Keys.DELAY_SECONDS] = seconds.coerceIn(2, 30) }
    }

    suspend fun setDailyCap(cap: Int) {
        context.outreachDataStore.edit { it[Keys.DAILY_CAP] = cap.coerceIn(5, 200) }
    }

    suspend fun incrementSentTodayAndCursor() {
        val today = OutreachSettings.todayDateKey()
        context.outreachDataStore.edit { prefs ->
            val currentDate = prefs[Keys.SENT_TODAY_DATE] ?: today
            val baseCount = if (currentDate == today) (prefs[Keys.SENT_TODAY_COUNT] ?: 0) else 0
            prefs[Keys.SENT_TODAY_DATE] = today
            prefs[Keys.SENT_TODAY_COUNT] = baseCount + 1
            prefs[Keys.ROTATION_CURSOR] = (prefs[Keys.ROTATION_CURSOR] ?: 0) + 1
        }
    }

    suspend fun restoreNonSecretPreferences(settings: OutreachSettings) {
        context.outreachDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_DISTRICT] = settings.activeDistrict
            prefs[Keys.SUBJECT_MODE] = settings.subjectMode.key
            prefs[Keys.DELAY_SECONDS] = settings.delaySeconds.coerceIn(2, 30)
            prefs[Keys.DAILY_CAP] = settings.dailyCap.coerceIn(5, 200)
            prefs[Keys.SENT_TODAY_COUNT] = settings.sentTodayCount
            prefs[Keys.SENT_TODAY_DATE] = settings.sentTodayDate
            prefs[Keys.ROTATION_CURSOR] = settings.subjectRotationCursor
        }
    }
}
