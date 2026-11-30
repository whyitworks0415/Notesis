package com.notesis

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Controls Easy mode (default for everyone) vs Expert mode (only switchable
 * when the developer/build code is active in About · Help).
 */
internal enum class ExperienceMode {
    EASY,
    EXPERT,
}

/** Pure policy: Expert mode is only ever active when the build code is enabled too. */
internal fun effectiveExperienceMode(buildCodeActive: Boolean, wantsExpert: Boolean): ExperienceMode =
    if (buildCodeActive && wantsExpert) ExperienceMode.EXPERT else ExperienceMode.EASY

internal object AppExperience {
    private const val PREFS = "updates"
    private const val KEY_EXPERT = "expertMode"

    private var initialized = false

    var buildCodeActive by mutableStateOf(false)
        private set

    var wantsExpert by mutableStateOf(false)
        private set

    val mode: ExperienceMode
        get() = effectiveExperienceMode(buildCodeActive, wantsExpert)

    val isEasy: Boolean
        get() = mode == ExperienceMode.EASY

    val isExpert: Boolean
        get() = mode == ExperienceMode.EXPERT

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        buildCodeActive = AppUpdate.isBeta(app)
        wantsExpert = buildCodeActive && prefs.getBoolean(KEY_EXPERT, false)
    }

    fun setBuildCodeActive(context: Context, active: Boolean) {
        val app = context.applicationContext
        AppUpdate.setBeta(app, active)
        buildCodeActive = active
        if (!active) {
            wantsExpert = false
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_EXPERT, false).apply()
        }
    }

    fun setExpertMode(context: Context, expert: Boolean) {
        val app = context.applicationContext
        val allow = buildCodeActive && expert
        wantsExpert = allow
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_EXPERT, allow).apply()
    }
}
