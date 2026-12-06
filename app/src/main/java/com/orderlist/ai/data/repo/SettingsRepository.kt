package com.orderlist.ai.data.repo

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.orderlist.ai.data.remote.AiConfig
import com.orderlist.ai.data.remote.AiMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    ;

    val label: String
        get() = when (this) {
            SYSTEM -> "Ikuti sistem"
            LIGHT -> "Terang"
            DARK -> "Gelap"
        }
}

data class AppSettings(
    val backendUrl: String = "",
    val appToken: String = "",
    val useAi: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val autoSaveCatalog: Boolean = true,
    val aiMode: AiMode = AiMode.BACKEND,
    /** Gemini key typed by the user for [AiMode.GEMINI_DIRECT]. Never shipped with the app. */
    val geminiKey: String = "",
    val geminiModel: String = AiConfig.DEFAULT_GEMINI_MODEL,
) {
    val aiConfig: AiConfig
        get() = AiConfig(
            backendUrl = backendUrl,
            appToken = appToken,
            useAi = useAi,
            mode = aiMode,
            geminiKey = geminiKey,
            geminiModel = geminiModel,
        )
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "orderlist_settings")

/**
 * Local settings.
 *
 * A provider API key is only present when the user explicitly chooses [AiMode.GEMINI_DIRECT],
 * and even then it is typed on the device: it is not part of the APK and it is excluded from
 * Android cloud backup (see `res/xml/backup_rules.xml`).
 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val backendUrl = stringPreferencesKey("backend_url")
        val appToken = stringPreferencesKey("app_token")
        val useAi = booleanPreferencesKey("use_ai")
        val themeMode = stringPreferencesKey("theme_mode")
        val autoSaveCatalog = booleanPreferencesKey("auto_save_catalog")
        val aiMode = stringPreferencesKey("ai_mode")
        val geminiKey = stringPreferencesKey("gemini_key")
        val geminiModel = stringPreferencesKey("gemini_model")
    }

    val settings: Flow<AppSettings> = context.dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences ->
            AppSettings(
                backendUrl = preferences[Keys.backendUrl].orEmpty(),
                appToken = preferences[Keys.appToken].orEmpty(),
                useAi = preferences[Keys.useAi] ?: true,
                themeMode = runCatching {
                    ThemeMode.valueOf(preferences[Keys.themeMode] ?: ThemeMode.SYSTEM.name)
                }.getOrDefault(ThemeMode.SYSTEM),
                autoSaveCatalog = preferences[Keys.autoSaveCatalog] ?: true,
                aiMode = runCatching {
                    AiMode.valueOf(preferences[Keys.aiMode] ?: AiMode.BACKEND.name)
                }.getOrDefault(AiMode.BACKEND),
                geminiKey = preferences[Keys.geminiKey].orEmpty(),
                geminiModel = preferences[Keys.geminiModel].orEmpty()
                    .ifBlank { AiConfig.DEFAULT_GEMINI_MODEL },
            )
        }

    suspend fun setBackendUrl(url: String) {
        context.dataStore.edit { it[Keys.backendUrl] = url.trim() }
    }

    suspend fun setAppToken(token: String) {
        context.dataStore.edit { it[Keys.appToken] = token.trim() }
    }

    suspend fun setUseAi(enabled: Boolean) {
        context.dataStore.edit { it[Keys.useAi] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.themeMode] = mode.name }
    }

    suspend fun setAutoSaveCatalog(enabled: Boolean) {
        context.dataStore.edit { it[Keys.autoSaveCatalog] = enabled }
    }

    suspend fun setAiMode(mode: AiMode) {
        context.dataStore.edit { it[Keys.aiMode] = mode.name }
    }

    suspend fun setGeminiKey(key: String) {
        context.dataStore.edit { it[Keys.geminiKey] = key.trim() }
    }

    suspend fun setGeminiModel(model: String) {
        context.dataStore.edit {
            it[Keys.geminiModel] = model.trim().ifBlank { AiConfig.DEFAULT_GEMINI_MODEL }
        }
    }
}
