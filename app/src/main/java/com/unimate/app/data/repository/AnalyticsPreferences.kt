package com.unimate.app.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.unimate.app.data.local.userPreferences
import com.unimate.app.domain.analytics.AnalyticsSettings
import com.unimate.app.domain.analytics.SignatureTargets
import com.unimate.app.domain.analytics.SubjectKey
import org.json.JSONObject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal const val SignatureTargetsPreference = "signature_targets"

class AnalyticsPreferences(context: Context) {
    private val store = context.applicationContext.userPreferences
    private val key = stringPreferencesKey("attendance_analytics")
    private val signatureKey = stringPreferencesKey(SignatureTargetsPreference)
    val values = store.data.map { decode(it[key]) }.distinctUntilChanged()
    val signatureTargets = store.data.map { decodeSignatures(it[signatureKey]) }.distinctUntilChanged()

    suspend fun saveSignatureTarget(semester: Long?, module: SubjectKey?, target: Int?) {
        require(target == null || target in 1..10_000)
        store.edit { preferences ->
            val next = decodeSignatures(preferences[signatureKey]).updated(semester, module, target)
            preferences[signatureKey] = JSONObject().apply {
                put("global", next.global)
                put("semesters", JSONObject(next.semesters.mapKeys { it.key.toString() }))
                put("modules", JSONObject(next.modules))
            }.toString()
        }
    }

    suspend fun edit(update: (AnalyticsSettings) -> AnalyticsSettings) {
        store.edit { preferences ->
            val next = update(decode(preferences[key]))
            preferences[key] = JSONObject().apply {
                put("globalTarget", next.globalTarget)
                put("semesters", JSONObject(next.semesterTargets.mapKeys { it.key.toString() }))
                put("subjects", JSONObject(next.subjectTargets))
                put("warnings", next.warnings)
                put("warningMargin", next.warningMargin)
                put("monthlyTrend", next.preferMonthlyTrend)
            }.toString()
        }
    }

    private fun decode(raw: String?): AnalyticsSettings {
        val json = runCatching { JSONObject(raw ?: "{}") }.getOrDefault(JSONObject())
        return AnalyticsSettings(
            json.optInt("globalTarget", 8000).coerceIn(1, 10_000),
            json.optJSONObject("semesters")?.targets().orEmpty().mapNotNull { (key, value) ->
                key.toLongOrNull()?.let { it to value }
            }.toMap(),
            json.optJSONObject("subjects")?.targets().orEmpty(),
            json.optBoolean("warnings", true),
            json.optInt("warningMargin", 500).coerceIn(0, 2500),
            json.optBoolean("monthlyTrend", false),
        )
    }

    private fun decodeSignatures(raw: String?): SignatureTargets {
        val json = runCatching { JSONObject(raw ?: "{}") }.getOrDefault(JSONObject())
        return SignatureTargets(
            json.optInt("global", 8000).coerceIn(1, 10_000),
            json.optJSONObject("semesters")?.targets().orEmpty().mapNotNull { (id, value) ->
                id.toLongOrNull()?.let { it to value }
            }.toMap(),
            json.optJSONObject("modules")?.targets().orEmpty(),
        )
    }

    private fun JSONObject.targets() = keys().asSequence().mapNotNull { key ->
        optInt(key).takeIf { it in 1..10_000 }?.let { key to it }
    }.toMap()
}
