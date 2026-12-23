package com.example.sip

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import java.util.Locale

/**
 * Policy-compliant helper for guiding users to enable full-screen lockscreen calls,
 * OEM "Display pop-up windows while running in the background" / "Show on lock screen",
 * and unrestricted battery settings without using restricted SYSTEM_ALERT_WINDOW.
 */
object BackgroundPermissionHelper {
    private const val PREFS_NAME = "diallink_bg_prefs"
    private const val KEY_BG_POPUP_OPENED = "bg_popup_opened"
    private const val KEY_BG_POPUP_DISMISSED = "bg_popup_dismissed"

    fun canUseFullScreenCalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true
        } else {
            true
        }
    }

    fun isBatteryUnrestricted(context: Context): Boolean {
        val pm = context.getSystemService(PowerManager::class.java) ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun isOemWithBackgroundPopupToggle(): Boolean {
        val mfg = Build.MANUFACTURER.orEmpty().lowercase(Locale.US)
        return mfg.contains("xiaomi") ||
            mfg.contains("redmi") ||
            mfg.contains("poco") ||
            mfg.contains("oppo") ||
            mfg.contains("realme") ||
            mfg.contains("vivo") ||
            mfg.contains("oneplus") ||
            mfg.contains("tecno") ||
            mfg.contains("infinix") ||
            mfg.contains("itel")
    }

    fun isBackgroundPopupConfirmed(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_BG_POPUP_OPENED, false)
    }

    fun markBackgroundPopupConfirmed(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BG_POPUP_OPENED, true)
            .apply()
    }

    fun isBackgroundPopupDismissed(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_BG_POPUP_DISMISSED, false)
    }

    fun markBackgroundPopupDismissed(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BG_POPUP_DISMISSED, true)
            .apply()
    }

    fun openFullScreenIntentSettings(context: Context) {
        val opened = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }.isSuccess
        } else {
            false
        }
        if (!opened) {
            runCatching {
                val fallback = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            }
        }
    }

    /**
     * Opens OEM "Other permissions / Display pop-up windows while running in the background"
     * directly on Xiaomi/Redmi/POCO (MIUI/HyperOS), or App Info as a safe universal fallback.
     */
    fun openBackgroundPopupSettings(context: Context) {
        val pkg = context.packageName
        val mfg = Build.MANUFACTURER.orEmpty().lowercase(Locale.US)
        val candidates = mutableListOf<Intent>()

        if (mfg.contains("xiaomi") || mfg.contains("redmi") || mfg.contains("poco")) {
            candidates += Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                setClassName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.permissions.PermissionsEditorActivity"
                )
                putExtra("extra_pkgname", pkg)
            }
            candidates += Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                putExtra("extra_pkgname", pkg)
            }
        } else if (mfg.contains("oppo") || mfg.contains("realme") || mfg.contains("oneplus")) {
            candidates += Intent().apply {
                component = ComponentName(
                    "com.coloros.safecenter",
                    "com.coloros.safecenter.permission.floatwindow.FloatWindowListActivity"
                )
            }
        }

        candidates += Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$pkg")
        }

        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val ok = runCatching { context.startActivity(intent) }.isSuccess
            if (ok) {
                markBackgroundPopupConfirmed(context)
                return
            }
        }
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val opened = runCatching {
            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
        if (!opened) {
            runCatching {
                val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            }
        }
    }
}
