package com.unimate.app.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.unimate.app.data.local.userPreferences
import com.unimate.app.domain.ThemeMode
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

class SettingsRepository(context: Context) {
    private val preferences = context.applicationContext.userPreferences

    val themeMode: Flow<ThemeMode> = preferences.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { ThemeMode.fromPreference(it[THEME_MODE]) }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        preferences.edit { it[THEME_MODE] = themeMode.preferenceValue }
    }

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }
}
