package com.folenzo.app.ui

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.os.Build
import androidx.compose.ui.graphics.toArgb

/**
 * Light or dark from the very first frame. The in-app choice (Settings: light, dark or system) used to be applied only
 * once Compose drew, so someone who chose dark on a light phone saw a white flash at launch (and the reverse).
 * Android 12 and newer: the choice is handed to the system, which then paints even the launch window in it.
 * Older phones: the window colour is set before the first frame.
 */
internal object ThemeAtLaunch {
    private const val SYNCED = "theme_launch_synced"

    private fun stored(context: Context): String = context.getSharedPreferences("settings", 0).let { p ->
        p.getString("theme", null) ?: if (p.contains("dark")) (if (p.getBoolean("dark", false)) "dark" else "light") else "system"
    }

    /** Hands [theme] ("light", "dark" or "system") to the system on Android 12+. */
    fun apply(context: Context, theme: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val ui = context.getSystemService(UiModeManager::class.java) ?: return
        runCatching {
            ui.setApplicationNightMode(
                when (theme) { "dark" -> UiModeManager.MODE_NIGHT_YES; "light" -> UiModeManager.MODE_NIGHT_NO; else -> UiModeManager.MODE_NIGHT_AUTO },
            )
        }
        context.getSharedPreferences("settings", 0).edit().putBoolean(SYNCED, true).apply()
    }

    /** Call in onCreate before setContent: paints the window in the chosen theme's page colour. */
    fun beforeFirstFrame(activity: Activity) {
        val prefs = activity.getSharedPreferences("settings", 0)
        val theme = stored(activity)
        // People who chose a theme before this existed: hand it to the system once.
        if (!prefs.getBoolean(SYNCED, false) && theme != "system") apply(activity, theme)
        val dark = when (theme) {
            "dark" -> true
            "light" -> false
            else -> (activity.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        val bg = if (dark) DarkPalette.bg else LightPalette.bg
        activity.window.setBackgroundDrawable(ColorDrawable(bg.toArgb()))
    }
}
