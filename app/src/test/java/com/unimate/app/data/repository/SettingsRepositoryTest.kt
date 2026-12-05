package com.unimate.app.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.unimate.app.domain.ThemeMode
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsRepositoryTest {
    @get:Rule val directory = TemporaryFolder()

    @Test
    fun defaultsAndBothPreferencesSurviveReopeningTheStore() = runBlocking {
        val file = File(directory.root, "test.preferences_pb")
        withStore(file) { repository ->
            assertEquals(AppPreferences(), repository.settings.first())
            repository.completeOnboarding()
            repository.setThemeMode(ThemeMode.LIGHT)
        }
        withStore(file) { repository ->
            assertEquals(AppPreferences(ThemeMode.LIGHT, true), repository.settings.first())
            repository.setThemeMode(ThemeMode.DARK)
        }
        withStore(file) { repository ->
            assertEquals(AppPreferences(ThemeMode.DARK, true), repository.settings.first())
        }
    }

    @Test
    fun foundationThemeLoadsWhenOnboardingKeyIsMissing() = runBlocking {
        val file = File(directory.root, "foundation.preferences_pb")
        val job = SupervisorJob()
        try {
            val store = openStore(file, CoroutineScope(Dispatchers.IO + job))
            store.edit { it[stringPreferencesKey("theme_mode")] = "dark" }
            assertEquals(AppPreferences(ThemeMode.DARK, false), SettingsRepository(store).settings.first())
        } finally {
            job.cancelAndJoin()
        }
    }

    private suspend fun withStore(file: File, block: suspend (SettingsRepository) -> Unit) {
        val job = SupervisorJob()
        try {
            block(SettingsRepository(openStore(file, CoroutineScope(Dispatchers.IO + job))))
        } finally {
            job.cancelAndJoin()
        }
    }

    // The JVM FileStorage rename cannot replace an existing file on Windows.
    private fun openStore(file: File, scope: CoroutineScope) =
        PreferenceDataStoreFactory.create(
            storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) { file.toOkioPath() },
            scope = scope,
        )
}
