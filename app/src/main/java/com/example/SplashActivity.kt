package com.example

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge

/**
 * Lightweight translucent launcher entry point that bypasses Android 12+'s flat solid-color
 * system StartingWindow so the user sees the exact full-screen wavy blue background and ONE
 * crisp rounded-square NxtSip logo immediately on launch, then opens straight into MainActivity.
 */
class SplashActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var launchedMain = false

    private val openMainRunnable = Runnable {
        openMainAndFinish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // If the app task is already open, resume it immediately with zero splash replay.
        if (!isTaskRoot &&
            intent?.hasCategory(Intent.CATEGORY_LAUNCHER) == true &&
            intent?.action == Intent.ACTION_MAIN
        ) {
            finish()
            return
        }

        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContentView(R.layout.activity_splash)
        handler.postDelayed(openMainRunnable, SPLASH_DURATION_MS)
    }

    private fun openMainAndFinish() {
        if (launchedMain || isFinishing || isDestroyed) return
        launchedMain = true
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        startActivity(mainIntent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(openMainRunnable)
        super.onDestroy()
    }

    companion object {
        private const val SPLASH_DURATION_MS = 650L
    }
}
