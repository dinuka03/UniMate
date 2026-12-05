package com.unimate.app.data.local

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore

internal val Context.userPreferences by preferencesDataStore(name = "user_preferences")
