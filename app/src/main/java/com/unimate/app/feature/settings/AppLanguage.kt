package com.unimate.app.feature.settings

import android.content.Context
import android.content.res.Configuration
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.Locale

internal val appLanguage = stringPreferencesKey("app_language")

internal fun Context.localized(language: String?): Context =
    if (language !in listOf("en", "si")) this
    else createConfigurationContext(Configuration(resources.configuration).apply {
        setLocale(Locale.forLanguageTag(requireNotNull(language)))
    })
