package app.glint.settings

import android.content.Context
import android.telephony.TelephonyManager
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.glint.currency.CurrencyCatalog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.Locale

enum class AiBackend { AUTO, GPU, CPU }

data class Settings(
    val homeCurrency: String,
    val scanCurrency: String,
    val autoDetectScanCurrency: Boolean,
    val haptics: Boolean,
    val sounds: Boolean,
    val deepThinking: Boolean,
    val aiBackend: AiBackend,
    val autoUpdate: Boolean,
    val modelOnMobileData: Boolean,
    val onboarded: Boolean,
)

private val Context.dataStore by preferencesDataStore(name = "glint_settings")

class SettingsRepository(private val context: Context) {
    private object K {
        val home = stringPreferencesKey("home_currency")
        val scan = stringPreferencesKey("scan_currency")
        val autoScan = booleanPreferencesKey("auto_scan_currency")
        val haptics = booleanPreferencesKey("haptics")
        val sounds = booleanPreferencesKey("sounds")
        val deep = booleanPreferencesKey("deep_thinking")
        val backend = stringPreferencesKey("ai_backend")
        val autoUpdate = booleanPreferencesKey("auto_update")
        val mobileData = booleanPreferencesKey("model_mobile_data")
        val onboarded = booleanPreferencesKey("onboarded")
        val lastUpdateCheck = longPreferencesKey("last_update_check")
        val skippedVersion = longPreferencesKey("skipped_version")
    }

    private val defaultHome: String =
        CurrencyCatalog.countryToCurrency[Locale.getDefault().country.uppercase()] ?: "USD"

    val settings: Flow<Settings> = context.dataStore.data.map { p -> p.toSettings() }

    private fun Preferences.toSettings() = Settings(
        homeCurrency = this[K.home] ?: defaultHome,
        scanCurrency = this[K.scan] ?: (networkCurrency() ?: if (defaultHome == "USD") "EUR" else "USD"),
        autoDetectScanCurrency = this[K.autoScan] ?: true,
        haptics = this[K.haptics] ?: true,
        sounds = this[K.sounds] ?: true,
        deepThinking = this[K.deep] ?: false,
        aiBackend = this[K.backend]?.let { runCatching { AiBackend.valueOf(it) }.getOrNull() } ?: AiBackend.AUTO,
        autoUpdate = this[K.autoUpdate] ?: true,
        modelOnMobileData = this[K.mobileData] ?: false,
        onboarded = this[K.onboarded] ?: false,
    )

    suspend fun current(): Settings = settings.first()

    /**
     * Currency of the mobile network the phone is on right now. Works offline (it comes from
     * the cell tower, not the internet) and needs no permission. Null on Wi-Fi-only devices.
     */
    fun networkCurrency(): String? {
        val tm = context.getSystemService(TelephonyManager::class.java) ?: return null
        val iso = tm.networkCountryIso?.uppercase()?.takeIf { it.length == 2 } ?: return null
        return CurrencyCatalog.countryToCurrency[iso]
    }

    /** Country name of the current mobile network, e.g. "India" — a strong hint for the AI. */
    fun networkCountryName(): String? {
        val iso = context.getSystemService(TelephonyManager::class.java)?.networkCountryIso?.uppercase()
            ?.takeIf { it.length == 2 } ?: return null
        return Locale("", iso).getDisplayCountry(Locale.ENGLISH)
    }

    /**
     * If auto-detect is on and the phone is on a foreign network, switch the scan currency.
     * Returns the new currency when it changed, so the UI can say "Looks like you're in India".
     */
    suspend fun applyLocationHint(): String? {
        val s = current()
        if (!s.autoDetectScanCurrency) return null
        val net = networkCurrency() ?: return null
        if (net == s.homeCurrency || net == s.scanCurrency) return null
        setScanCurrency(net)
        return net
    }

    suspend fun setHomeCurrency(code: String) = context.dataStore.edit { it[K.home] = code }
    suspend fun setScanCurrency(code: String) = context.dataStore.edit { it[K.scan] = code }
    suspend fun swapCurrencies() = context.dataStore.edit {
        val s = it.toSettings()
        it[K.home] = s.scanCurrency; it[K.scan] = s.homeCurrency
    }
    suspend fun setAutoDetect(v: Boolean) = context.dataStore.edit { it[K.autoScan] = v }
    suspend fun setHaptics(v: Boolean) = context.dataStore.edit { it[K.haptics] = v }
    suspend fun setSounds(v: Boolean) = context.dataStore.edit { it[K.sounds] = v }
    suspend fun setDeepThinking(v: Boolean) = context.dataStore.edit { it[K.deep] = v }
    suspend fun setAiBackend(v: AiBackend) = context.dataStore.edit { it[K.backend] = v.name }
    suspend fun setAutoUpdate(v: Boolean) = context.dataStore.edit { it[K.autoUpdate] = v }
    suspend fun setModelOnMobileData(v: Boolean) = context.dataStore.edit { it[K.mobileData] = v }
    /** Tests only: start each test from a first-launch state. */
    internal suspend fun clearAll() = context.dataStore.edit { it.clear() }

    suspend fun setOnboarded() = context.dataStore.edit { it[K.onboarded] = true }

    suspend fun lastUpdateCheck(): Long = context.dataStore.data.first()[K.lastUpdateCheck] ?: 0L
    suspend fun markUpdateCheck(now: Long) = context.dataStore.edit { it[K.lastUpdateCheck] = now }
    suspend fun skippedVersion(): Long = context.dataStore.data.first()[K.skippedVersion] ?: 0L
    suspend fun skipVersion(code: Long) = context.dataStore.edit { it[K.skippedVersion] = code }
}
