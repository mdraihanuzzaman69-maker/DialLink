package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dialLinkPrefs: DataStore<Preferences> by preferencesDataStore(name = "diallink_prefs")

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

data class AppPreferences(
    val currencySymbol: String = "৳",
    val defaultCodec: String = "PCMU",
    val dtmfTonesEnabled: Boolean = true,
    val autoRecordCalls: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val accentPreset: Int = 0
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val CURRENCY_SYMBOL = stringPreferencesKey("currency_symbol")
        val DEFAULT_CODEC = stringPreferencesKey("default_codec")
        val DTMF_TONES = booleanPreferencesKey("dtmf_tones")
        val AUTO_RECORD = booleanPreferencesKey("auto_record")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
    }

    val preferences: Flow<AppPreferences> = context.dialLinkPrefs.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: ThemeMode.LIGHT.name
        val theme = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.LIGHT)
        val preset = prefs[Keys.ACCENT_PRESET]?.toIntOrNull() ?: 0
        AppPreferences(
            currencySymbol = prefs[Keys.CURRENCY_SYMBOL] ?: "৳",
            defaultCodec = prefs[Keys.DEFAULT_CODEC] ?: "PCMU",
            dtmfTonesEnabled = prefs[Keys.DTMF_TONES] ?: true,
            autoRecordCalls = prefs[Keys.AUTO_RECORD] ?: false,
            themeMode = theme,
            accentPreset = preset
        )
    }

    suspend fun setCurrencySymbol(symbol: String) {
        context.dialLinkPrefs.edit { it[Keys.CURRENCY_SYMBOL] = symbol }
    }

    suspend fun setDefaultCodec(codec: String) {
        context.dialLinkPrefs.edit { it[Keys.DEFAULT_CODEC] = codec }
    }

    suspend fun setDtmfTonesEnabled(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.DTMF_TONES] = enabled }
    }

    suspend fun setAutoRecordCalls(enabled: Boolean) {
        context.dialLinkPrefs.edit { it[Keys.AUTO_RECORD] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dialLinkPrefs.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun cycleAccentPreset(current: Int) {
        context.dialLinkPrefs.edit { it[Keys.ACCENT_PRESET] = ((current + 1) % 3).toString() }
    }
}
