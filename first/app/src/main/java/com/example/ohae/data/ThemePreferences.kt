package com.example.ohae.data

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

class ThemePreferences(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    var mode: Int
        get() = preferences.getInt("theme", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        set(value) { preferences.edit().putInt("theme", value).apply() }
    var haptics: Boolean
        get() = preferences.getBoolean("haptics", true)
        set(value) { preferences.edit().putBoolean("haptics", value).apply() }
    var sounds: Boolean
        get() = preferences.getBoolean("sounds", true)
        set(value) { preferences.edit().putBoolean("sounds", value).apply() }
    fun applyTheme() = AppCompatDelegate.setDefaultNightMode(mode)
}
