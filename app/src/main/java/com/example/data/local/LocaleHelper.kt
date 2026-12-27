package com.example.data.local

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

object LocaleHelper {
    private const val PREFS_NAME = "diallink_locale_prefs"
    private const val KEY_LANG = "app_language"

    fun getSavedLanguage(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANG, "SYSTEM")
            ?.uppercase()
            ?: "SYSTEM"
    }

    fun persistLanguage(context: Context, code: String) {
        val normalized = when (code.uppercase()) {
            "EN", "BN" -> code.uppercase()
            else -> "SYSTEM"
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANG, normalized)
            .apply()
    }

    fun applyLanguage(activity: Activity?, code: String) {
        if (activity == null) return
        val normalized = when (code.uppercase()) {
            "EN", "BN" -> code.uppercase()
            else -> "SYSTEM"
        }
        persistLanguage(activity, normalized)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val lm = activity.getSystemService(LocaleManager::class.java)
            lm?.applicationLocales = when (normalized) {
                "EN" -> LocaleList.forLanguageTags("en")
                "BN" -> LocaleList.forLanguageTags("bn")
                else -> LocaleList.getEmptyLocaleList()
            }
        } else {
            activity.recreate()
        }
    }

    fun wrapContext(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return base
        }
        val code = getSavedLanguage(base)
        if (code == "SYSTEM") return base
        val locale = when (code) {
            "BN" -> Locale("bn", "BD")
            "EN" -> Locale.ENGLISH
            else -> return base
        }
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    fun systemLanguageDisplayName(): String {
        val sys = Locale.getDefault()
        return sys.displayLanguage.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(sys) else it.toString()
        }.ifBlank { "English" }
    }
}
