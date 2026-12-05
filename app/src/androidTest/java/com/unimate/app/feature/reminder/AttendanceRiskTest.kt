package com.unimate.app.feature.reminder

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.unimate.app.data.local.LectureResponse
import com.unimate.app.data.local.UniMateDatabase
import com.unimate.app.data.repository.AttendanceRepository
import com.unimate.app.data.repository.CalendarRepository
import com.unimate.app.data.repository.NoticePreferences
import com.unimate.app.data.repository.ScheduleRepository
import com.unimate.app.domain.analytics.AnalyticsSettings
import com.unimate.app.domain.reminder.Answers
import com.unimate.app.domain.reminder.Candidate
import com.unimate.app.domain.reminder.NoticeSettings
import com.unimate.app.domain.reminder.ReminderKind
import com.unimate.app.domain.timetable.ScheduleDraft
import com.unimate.app.domain.timetable.SessionRule
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AttendanceRiskTest {
    @Test fun riskAndRecoveryHonorPermissionQuietHoursPersistentDeduplicationAndCooldown() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val db=Room.inMemoryDatabaseBuilder(context,UniMateDatabase::class.java).build()
        try {
            val calendar=CalendarRepository(db)
            val schedule=ScheduleRepository(db,calendar)
            val day=LocalDate.of(2030,1,7)
            val term=schedule.activate(ScheduleDraft(name="Fixture",start=day.toString(),end=day.toString(),zone="UTC",
                rules=listOf(SessionRule(code="CS1001",title="Networks",weekday=day.dayOfWeek.value,start="09:00",end="10:00"))))
            val row=AttendanceRepository(db,schedule).records.first().single()
            val platform=Platform()
            fun engine(at: String) = ReminderEngine(db,schedule,calendar,NoticePreferences(context),platform,
                Clock.fixed(Instant.parse(at),ZoneOffset.UTC),flowOf(NoticeSettings(morning=false,before=false,after=false)),
                flowOf(AnalyticsSettings()))
            val denied=engine("2030-01-07T12:00:00Z")
            denied.refresh(deliver=true)
            assertTrue(platform.posted.isEmpty())
            db.reminderDao().saveResponse(LectureResponse(row.id,row.slot.timing,Answers(availability="on",actual="no"),row.endAt))
            denied.refresh(deliver=true)
            assertTrue(platform.posted.isEmpty())
            platform.permitted=true
            val asleep=engine("2030-01-07T23:00:00Z")
            asleep.refresh(deliver=true)
            assertEquals(Instant.parse("2030-01-08T06:00:00Z").toEpochMilli(),asleep.overview.value.next)
            assertTrue(platform.posted.isEmpty())
            val morning=engine("2030-01-08T06:00:00Z")
            morning.refresh(deliver=true)
            engine("2030-01-08T06:30:00Z").refresh(deliver=true)
            assertEquals(1,platform.posted.size)
            assertEquals(ReminderKind.Risk,platform.posted.single().kind)
            assertEquals(term,platform.posted.single().reportSubject?.semester)
            db.reminderDao().saveResponse(LectureResponse(row.id,row.slot.timing,Answers(availability="on",actual="yes"),row.endAt+1))
            engine("2030-01-08T12:00:00Z").refresh(deliver=true)
            assertEquals(1,platform.posted.size)
            engine("2030-01-09T06:00:00Z").refresh(deliver=true)
            assertEquals(2,platform.posted.size)
            assertEquals("Attendance recovered",platform.posted.last().title)
        } finally { db.close() }
    }

    private class Platform : ReminderPlatform {
        var permitted=false
        val posted=mutableListOf<Candidate>()
        override fun allowed()=permitted
        override fun schedule(at: Long?)=Unit
        override fun post(candidate: Candidate, attempt: Long, repeating: Boolean, silent: Boolean): Boolean {
            posted.add(candidate)
            return true
        }
        override fun dismiss(key: String)=Unit
    }
}
