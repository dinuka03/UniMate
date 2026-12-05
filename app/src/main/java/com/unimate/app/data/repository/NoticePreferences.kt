package com.unimate.app.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.unimate.app.data.local.userPreferences
import com.unimate.app.domain.reminder.NoticeSettings
import com.unimate.app.domain.reminder.RepeatLimit
import kotlinx.coroutines.flow.map
import org.json.JSONObject

class NoticePreferences(context: Context) {
    private val store = context.applicationContext.userPreferences
    private val key = stringPreferencesKey("notification_settings")
    val settings = store.data.map { preferences -> decode(preferences[key]) }

    suspend fun change(transform: (NoticeSettings) -> NoticeSettings) {
        store.edit { preferences ->
            val s = transform(decode(preferences[key]))
            preferences[key] = JSONObject().apply {
                put("enabled", s.enabled)
                put("morning", s.morning)
                put("morningMinute", s.morningMinute)
                put("weekdays", s.weekdays)
                put("emptyMorning", s.emptyMorning)
                put("holidayMorning", s.holidayMorning)
                put("before", s.before)
                put("beforeMinutes", s.beforeMinutes)
                put("after", s.after)
                put("repeat", s.repeat)
                put("repeatMinutes", s.repeatMinutes)
                put("limit", s.limit.name)
                put("snoozeMinutes", s.snoozeMinutes)
                put("quiet", s.quiet)
                put("quietStart", s.quietStart)
                put("quietEnd", s.quietEnd)
                put("daily", s.daily)
                put("dailyMinute", s.dailyMinute)
                put("weekly", s.weekly)
                put("weeklyMinute", s.weeklyMinute)
                put("events", s.events)
            }.toString()
        }
    }

    private fun decode(raw: String?): NoticeSettings {
        val d = NoticeSettings()
        val json = raw?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return d
        fun minute(key: String, default: Int) = json.optInt(key, default).coerceIn(0, 1439)
        fun interval(key: String, default: Int) = json.optInt(key, default).coerceIn(1, 1440)
        return NoticeSettings(
            enabled = json.optBoolean("enabled", d.enabled),
            morning = json.optBoolean("morning", d.morning),
            morningMinute = minute("morningMinute", d.morningMinute),
            weekdays = json.optInt("weekdays", d.weekdays) and 127,
            emptyMorning = json.optBoolean("emptyMorning", d.emptyMorning),
            holidayMorning = json.optBoolean("holidayMorning", d.holidayMorning),
            before = json.optBoolean("before", d.before),
            beforeMinutes = interval("beforeMinutes", d.beforeMinutes),
            after = json.optBoolean("after", d.after),
            repeat = json.optBoolean("repeat", d.repeat),
            repeatMinutes = interval("repeatMinutes", d.repeatMinutes),
            limit = RepeatLimit.entries.firstOrNull { it.name == json.optString("limit") } ?: d.limit,
            snoozeMinutes = interval("snoozeMinutes", d.snoozeMinutes),
            quiet = json.optBoolean("quiet", d.quiet),
            quietStart = minute("quietStart", d.quietStart),
            quietEnd = minute("quietEnd", d.quietEnd),
            daily = json.optBoolean("daily", d.daily),
            dailyMinute = minute("dailyMinute", d.dailyMinute),
            weekly = json.optBoolean("weekly", d.weekly),
            weeklyMinute = minute("weeklyMinute", d.weeklyMinute),
            events = json.optBoolean("events", d.events),
        )
    }
}
