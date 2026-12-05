package com.unimate.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.unimate.app.data.repository.AppPreferences
import com.unimate.app.data.repository.SettingsRepository
import com.unimate.app.domain.ThemeMode
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {
    val preferences: StateFlow<AppPreferences?> = repository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _saveFailed = MutableStateFlow(false)
    val saveFailed = _saveFailed.asStateFlow()

    fun setThemeMode(themeMode: ThemeMode) = save { repository.setThemeMode(themeMode) }

    fun completeOnboarding() = save { repository.completeOnboarding() }

    private fun save(change: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                change()
                _saveFailed.value = false
            } catch (_: IOException) {
                _saveFailed.value = true
            }
        }
    }
}
