package com.unimate.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.unimate.app.data.local.userPreferences
import com.unimate.app.domain.ThemeMode
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

data class AppPreferences(val themeMode: ThemeMode = ThemeMode.SYSTEM, val onboarded: Boolean = false)

class SettingsRepository(private val preferences: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.userPreferences)

    val settings: Flow<AppPreferences> = preferences.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { AppPreferences(ThemeMode.fromPreference(it[THEME_MODE]), it[ONBOARDED] ?: false) }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        preferences.edit { it[THEME_MODE] = themeMode.preferenceValue }
    }

    suspend fun completeOnboarding() {
        preferences.edit { it[ONBOARDED] = true }
    }

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ONBOARDED = booleanPreferencesKey("onboarding_complete")
    }
}
