package com.example

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge

/**
 * Lightweight translucent launcher entry point with a smooth hardware-accelerated entrance
 * (gentle wave drift, spring-settled NxtSip logo, soft cyan signal halo pulse, rising wordmark)
 * and a seamless cross-fade transition directly into MainActivity — zero OS preview duplication.
 */
class SplashActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var launchedMain = false
    private var waveBgView: View? = null
    private var glowView: View? = null
    private var logoView: View? = null
    private var brandGroupView: View? = null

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
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContentView(R.layout.activity_splash)

        // Pre-warm Room database while splash plays so MainActivity opens straight into Home
        // the instant the logo + wave dissolve together.
        val appCtx = applicationContext
        Thread {
            runCatching {
                com.example.data.local.DialLinkDatabase.getInstance(appCtx).openHelper.readableDatabase
            }
        }.apply {
            isDaemon = true
            start()
        }

        waveBgView = findViewById(R.id.splash_wave_bg)
        glowView = findViewById(R.id.splash_glow)
        logoView = findViewById(R.id.splash_logo)
        brandGroupView = findViewById(R.id.splash_brand_group)

        val animationsEnabled = areAnimationsEnabled()
        if (animationsEnabled) {
            startEntranceAnimation()
            handler.postDelayed(openMainRunnable, SPLASH_DURATION_MS)
        } else {
            glowView?.alpha = 0.35f
            brandGroupView?.alpha = 1f
            handler.postDelayed(openMainRunnable, REDUCED_MOTION_DURATION_MS)
        }
    }

    private fun startEntranceAnimation() {
        val density = resources.displayMetrics.density
        val easeOutQuint = PathInterpolator(0.22f, 1f, 0.36f, 1f)
        val logoSpring = OvershootInterpolator(1.3f)

        // 1. Silky Ken Burns drift on the blue silk wave backdrop
        waveBgView?.apply {
            scaleX = 1.09f
            scaleY = 1.09f
            translationY = 14f * density
            animate()
                .scaleX(1.0f)
                .scaleY(1.0f)
                .translationY(0f)
                .setDuration(900L)
                .setInterpolator(easeOutQuint)
                .withLayer()
                .start()
        }

        // 2. Crisp rounded-square logo spring settle (already visible on frame 0 — zero blank flash)
        logoView?.apply {
            scaleX = 0.82f
            scaleY = 0.82f
            alpha = 0.92f
            animate()
                .scaleX(1.0f)
                .scaleY(1.0f)
                .alpha(1.0f)
                .setDuration(500L)
                .setInterpolator(logoSpring)
                .withLayer()
                .start()
        }

        // 3. Soft radial cyan-blue VoIP signal glow expanding behind the logo
        glowView?.apply {
            scaleX = 0.65f
            scaleY = 0.65f
            alpha = 0f
            animate()
                .scaleX(1.18f)
                .scaleY(1.18f)
                .alpha(0.85f)
                .setStartDelay(60L)
                .setDuration(420L)
                .setInterpolator(easeOutQuint)
                .withLayer()
                .withEndAction {
                    if (!isFinishing && !isDestroyed) {
                        animate()
                            .scaleX(1.30f)
                            .scaleY(1.30f)
                            .alpha(0.32f)
                            .setDuration(400L)
                            .setInterpolator(easeOutQuint)
                            .start()
                    }
                }
                .start()
        }

        // 4. Sleek NxtSip wordmark + tagline rising gently underneath
        brandGroupView?.apply {
            alpha = 0f
            translationY = 14f * density
            animate()
                .alpha(1.0f)
                .translationY(0f)
                .setStartDelay(160L)
                .setDuration(420L)
                .setInterpolator(easeOutQuint)
                .withLayer()
                .start()
        }
    }

    private fun areAnimationsEnabled(): Boolean {
        val scale = runCatching {
            Settings.Global.getFloat(
                contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
        return scale > 0f && (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled())
    }

    private fun openMainAndFinish() {
        if (launchedMain || isFinishing || isDestroyed) return
        launchedMain = true
        val mainIntent = Intent(this, MainActivity::class.java)
        startActivity(mainIntent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(
                OVERRIDE_TRANSITION_OPEN,
                R.anim.splash_main_enter,
                R.anim.splash_exit
            )
            overrideActivityTransition(
                OVERRIDE_TRANSITION_CLOSE,
                R.anim.splash_main_enter,
                R.anim.splash_exit
            )
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.splash_main_enter, R.anim.splash_exit)
        }
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(openMainRunnable)
        waveBgView?.animate()?.cancel()
        glowView?.animate()?.cancel()
        logoView?.animate()?.cancel()
        brandGroupView?.animate()?.cancel()
        super.onDestroy()
    }

    companion object {
        private const val SPLASH_DURATION_MS = 920L
        private const val REDUCED_MOTION_DURATION_MS = 450L
    }
}
