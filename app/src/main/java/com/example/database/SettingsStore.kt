package com.example.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.AppSettings
import com.example.core.SortField
import com.example.core.SortOrder
import com.example.core.ThemeMode
import com.example.core.ViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.ruskSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rusk_settings"
)

class SettingsStore(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val COMPACT_DENSITY = booleanPreferencesKey("compact_density")
        val DEFAULT_SORT_FIELD = stringPreferencesKey("default_sort_field")
        val DEFAULT_SORT_ORDER = stringPreferencesKey("default_sort_order")
        val DEFAULT_VIEW_MODE = stringPreferencesKey("default_view_mode")
        val FOLDERS_FIRST = booleanPreferencesKey("folders_first")
        val SHOW_HIDDEN = booleanPreferencesKey("show_hidden")
        val THUMB_HIGH_QUALITY = booleanPreferencesKey("thumb_high_quality")
        val MAX_CACHE_MB = intPreferencesKey("max_cache_mb")
        val NETWORK_TIMEOUT_SEC = intPreferencesKey("network_timeout_sec")
        val MAX_CONCURRENT_TRANSFERS = intPreferencesKey("max_concurrent_transfers")
        val WIFI_ONLY_TRANSFERS = booleanPreferencesKey("wifi_only_transfers")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val VERIFY_TRANSFER_CHECKSUM = booleanPreferencesKey("verify_transfer_checksum")
        val TRASH_RETENTION_DAYS = intPreferencesKey("trash_retention_days")
        val BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock")
        val DIAGNOSTIC_LOGGING = booleanPreferencesKey("diagnostic_logging")
        val DEFAULT_OPEN_LOC = stringPreferencesKey("default_open_loc")
    }

    val settingsFlow: Flow<AppSettings> = context.ruskSettingsDataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            compactDensity = prefs[Keys.COMPACT_DENSITY] ?: true,
            defaultSortField = prefs[Keys.DEFAULT_SORT_FIELD]?.let {
                runCatching { SortField.valueOf(it) }.getOrNull()
            } ?: SortField.NAME,
            defaultSortOrder = prefs[Keys.DEFAULT_SORT_ORDER]?.let {
                runCatching { SortOrder.valueOf(it) }.getOrNull()
            } ?: SortOrder.ASC,
            defaultViewMode = prefs[Keys.DEFAULT_VIEW_MODE]?.let {
                runCatching { ViewMode.valueOf(it) }.getOrNull()
            } ?: ViewMode.COMPACT_LIST,
            foldersFirst = prefs[Keys.FOLDERS_FIRST] ?: true,
            showHiddenFiles = prefs[Keys.SHOW_HIDDEN] ?: false,
            thumbnailHighQuality = prefs[Keys.THUMB_HIGH_QUALITY] ?: true,
            maxCacheMb = prefs[Keys.MAX_CACHE_MB] ?: 128,
            networkTimeoutSeconds = prefs[Keys.NETWORK_TIMEOUT_SEC] ?: 20,
            maxConcurrentTransfers = prefs[Keys.MAX_CONCURRENT_TRANSFERS] ?: 2,
            wifiOnlyTransfers = prefs[Keys.WIFI_ONLY_TRANSFERS] ?: false,
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            verifyTransferChecksum = prefs[Keys.VERIFY_TRANSFER_CHECKSUM] ?: false,
            trashRetentionDays = prefs[Keys.TRASH_RETENTION_DAYS] ?: 30,
            biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK] ?: false,
            diagnosticLoggingEnabled = prefs[Keys.DIAGNOSTIC_LOGGING] ?: true,
            defaultOpeningLocation = prefs[Keys.DEFAULT_OPEN_LOC] ?: "hub"
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.ruskSettingsDataStore.edit { prefs ->
            val current = AppSettings(
                themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                    ?: ThemeMode.SYSTEM,
                compactDensity = prefs[Keys.COMPACT_DENSITY] ?: true,
                defaultSortField = prefs[Keys.DEFAULT_SORT_FIELD]?.let {
                    runCatching { SortField.valueOf(it) }.getOrNull()
                } ?: SortField.NAME,
                defaultSortOrder = prefs[Keys.DEFAULT_SORT_ORDER]?.let {
                    runCatching { SortOrder.valueOf(it) }.getOrNull()
                } ?: SortOrder.ASC,
                defaultViewMode = prefs[Keys.DEFAULT_VIEW_MODE]?.let {
                    runCatching { ViewMode.valueOf(it) }.getOrNull()
                } ?: ViewMode.COMPACT_LIST,
                foldersFirst = prefs[Keys.FOLDERS_FIRST] ?: true,
                showHiddenFiles = prefs[Keys.SHOW_HIDDEN] ?: false,
                thumbnailHighQuality = prefs[Keys.THUMB_HIGH_QUALITY] ?: true,
                maxCacheMb = prefs[Keys.MAX_CACHE_MB] ?: 128,
                networkTimeoutSeconds = prefs[Keys.NETWORK_TIMEOUT_SEC] ?: 20,
                maxConcurrentTransfers = prefs[Keys.MAX_CONCURRENT_TRANSFERS] ?: 2,
                wifiOnlyTransfers = prefs[Keys.WIFI_ONLY_TRANSFERS] ?: false,
                autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
                verifyTransferChecksum = prefs[Keys.VERIFY_TRANSFER_CHECKSUM] ?: false,
                trashRetentionDays = prefs[Keys.TRASH_RETENTION_DAYS] ?: 30,
                biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK] ?: false,
                diagnosticLoggingEnabled = prefs[Keys.DIAGNOSTIC_LOGGING] ?: true,
                defaultOpeningLocation = prefs[Keys.DEFAULT_OPEN_LOC] ?: "hub"
            )
            val next = transform(current)
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.COMPACT_DENSITY] = next.compactDensity
            prefs[Keys.DEFAULT_SORT_FIELD] = next.defaultSortField.name
            prefs[Keys.DEFAULT_SORT_ORDER] = next.defaultSortOrder.name
            prefs[Keys.DEFAULT_VIEW_MODE] = next.defaultViewMode.name
            prefs[Keys.FOLDERS_FIRST] = next.foldersFirst
            prefs[Keys.SHOW_HIDDEN] = next.showHiddenFiles
            prefs[Keys.THUMB_HIGH_QUALITY] = next.thumbnailHighQuality
            prefs[Keys.MAX_CACHE_MB] = next.maxCacheMb.coerceIn(16, 1024)
            prefs[Keys.NETWORK_TIMEOUT_SEC] = next.networkTimeoutSeconds.coerceIn(5, 120)
            prefs[Keys.MAX_CONCURRENT_TRANSFERS] = next.maxConcurrentTransfers.coerceIn(1, 6)
            prefs[Keys.WIFI_ONLY_TRANSFERS] = next.wifiOnlyTransfers
            prefs[Keys.AUTO_RECONNECT] = next.autoReconnect
            prefs[Keys.VERIFY_TRANSFER_CHECKSUM] = next.verifyTransferChecksum
            prefs[Keys.TRASH_RETENTION_DAYS] = next.trashRetentionDays.coerceIn(1, 365)
            prefs[Keys.BIOMETRIC_LOCK] = next.biometricLockEnabled
            prefs[Keys.DIAGNOSTIC_LOGGING] = next.diagnosticLoggingEnabled
            prefs[Keys.DEFAULT_OPEN_LOC] = next.defaultOpeningLocation
        }
    }

    /** Exports non-sensitive UI/behavior settings as JSON (excludes all credentials and host keys). */
    fun exportToJson(settings: AppSettings): String {
        return JSONObject().apply {
            put("app", "RUSK")
            put("version", 1)
            put("themeMode", settings.themeMode.name)
            put("compactDensity", settings.compactDensity)
            put("defaultSortField", settings.defaultSortField.name)
            put("defaultSortOrder", settings.defaultSortOrder.name)
            put("defaultViewMode", settings.defaultViewMode.name)
            put("foldersFirst", settings.foldersFirst)
            put("showHiddenFiles", settings.showHiddenFiles)
            put("thumbnailHighQuality", settings.thumbnailHighQuality)
            put("maxCacheMb", settings.maxCacheMb)
            put("networkTimeoutSeconds", settings.networkTimeoutSeconds)
            put("maxConcurrentTransfers", settings.maxConcurrentTransfers)
            put("wifiOnlyTransfers", settings.wifiOnlyTransfers)
            put("autoReconnect", settings.autoReconnect)
            put("verifyTransferChecksum", settings.verifyTransferChecksum)
            put("trashRetentionDays", settings.trashRetentionDays)
            put("defaultOpeningLocation", settings.defaultOpeningLocation)
        }.toString(2)
    }

    suspend fun importFromJson(jsonString: String): Boolean = runCatching {
        val obj = JSONObject(jsonString)
        update { cur ->
            cur.copy(
                themeMode = obj.optString("themeMode", cur.themeMode.name)
                    .let { runCatching { ThemeMode.valueOf(it) }.getOrDefault(cur.themeMode) },
                compactDensity = obj.optBoolean("compactDensity", cur.compactDensity),
                defaultSortField = obj.optString("defaultSortField", cur.defaultSortField.name)
                    .let { runCatching { SortField.valueOf(it) }.getOrDefault(cur.defaultSortField) },
                defaultSortOrder = obj.optString("defaultSortOrder", cur.defaultSortOrder.name)
                    .let { runCatching { SortOrder.valueOf(it) }.getOrDefault(cur.defaultSortOrder) },
                defaultViewMode = obj.optString("defaultViewMode", cur.defaultViewMode.name)
                    .let { runCatching { ViewMode.valueOf(it) }.getOrDefault(cur.defaultViewMode) },
                foldersFirst = obj.optBoolean("foldersFirst", cur.foldersFirst),
                showHiddenFiles = obj.optBoolean("showHiddenFiles", cur.showHiddenFiles),
                thumbnailHighQuality = obj.optBoolean("thumbnailHighQuality", cur.thumbnailHighQuality),
                maxCacheMb = obj.optInt("maxCacheMb", cur.maxCacheMb),
                networkTimeoutSeconds = obj.optInt("networkTimeoutSeconds", cur.networkTimeoutSeconds),
                maxConcurrentTransfers = obj.optInt("maxConcurrentTransfers", cur.maxConcurrentTransfers),
                wifiOnlyTransfers = obj.optBoolean("wifiOnlyTransfers", cur.wifiOnlyTransfers),
                autoReconnect = obj.optBoolean("autoReconnect", cur.autoReconnect),
                verifyTransferChecksum = obj.optBoolean("verifyTransferChecksum", cur.verifyTransferChecksum),
                trashRetentionDays = obj.optInt("trashRetentionDays", cur.trashRetentionDays),
                defaultOpeningLocation = obj.optString("defaultOpeningLocation", cur.defaultOpeningLocation)
            )
        }
        true
    }.getOrDefault(false)
}
