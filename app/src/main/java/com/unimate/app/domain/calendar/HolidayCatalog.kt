package com.unimate.app.domain.calendar

import java.io.Reader
import java.net.URI
import java.time.LocalDate
import java.util.Locale

data class HolidayEntry(val id: String, val details: EventDetails)

data class HolidaySource(
    val key: String,
    val year: Int,
    val sourceName: String,
    val sourceUrl: String,
    val verifiedOn: LocalDate,
    val bundled: Boolean,
)

data class HolidayCatalog(
    val id: String,
    val year: Int,
    val sourceName: String,
    val sourceUrl: String,
    val verifiedOn: LocalDate,
    val entries: List<HolidayEntry>,
) {
    val key: String get() = "$id:$year"

    fun eventId(entry: HolidayEntry): String = "holiday:$key:${entry.id}"
}

class HolidayFormatException(val line: Int) : IllegalArgumentException("Invalid holiday file at line $line")

object HolidayCatalogParser {
    private val identifier = Regex("[a-z0-9][a-z0-9-]{0,63}")
    private const val FORMAT = "unimate-holidays-v1"
    private const val MAX_CHARACTERS = 128 * 1024
    private const val MAX_ENTRIES = 500

    fun parse(reader: Reader): HolidayCatalog {
        val content = StringBuilder()
        val buffer = CharArray(4096)
        while (true) {
            val count = reader.read(buffer)
            if (count < 0) break
            if (content.length + count > MAX_CHARACTERS) throw HolidayFormatException(0)
            content.append(buffer, 0, count)
        }

        val lines = content.toString().removePrefix("\uFEFF").lineSequence().iterator()
        val metadata = if (lines.hasNext()) lines.next().split('\t').map(String::trim) else emptyList()
        if (metadata.size != 6 || metadata[0] != FORMAT || !identifier.matches(metadata[1])) {
            throw HolidayFormatException(1)
        }
        val year = metadata[2].toIntOrNull()?.takeIf { it in calendarYears } ?: throw HolidayFormatException(1)
        val url = runCatching { URI(metadata[4]) }.getOrNull()
        if (metadata[3].isBlank() || url?.scheme != "https" || url.host.isNullOrBlank() || url.userInfo != null) {
            throw HolidayFormatException(1)
        }
        val verified = parseDate(metadata[5], 1)
        val entries = mutableListOf<HolidayEntry>()
        val ids = mutableSetOf<String>()
        val occurrences = mutableSetOf<Triple<String, LocalDate, LocalDate>>()
        var lineNumber = 1
        while (lines.hasNext()) {
            val line = lines.next()
            lineNumber++
            if (line.isBlank()) continue
            val fields = line.split('\t').map(String::trim)
            if (fields.size !in 5..6 || entries.size >= MAX_ENTRIES || !identifier.matches(fields[0]) ||
                !ids.add(fields[0]) || fields[4].isBlank()
            ) throw HolidayFormatException(lineNumber)
            val category = EventCategory.holidayCategories.firstOrNull { it.name == fields[3] }
                ?: throw HolidayFormatException(lineNumber)
            val start = parseDate(fields[1], lineNumber)
            val end = parseDate(fields[2].ifBlank { fields[1] }, lineNumber)
            if (start.year != year || end.year != year || end < start ||
                !occurrences.add(Triple(fields[4].lowercase(Locale.ROOT), start, end))
            ) throw HolidayFormatException(lineNumber)
            entries += HolidayEntry(
                fields[0],
                EventDetails(fields[4], start, end, category, fields.getOrElse(5) { "" }),
            )
        }
        if (entries.isEmpty()) throw HolidayFormatException(2)
        return HolidayCatalog(metadata[1], year, metadata[3], metadata[4], verified, entries)
    }

    private fun parseDate(value: String, line: Int): LocalDate =
        runCatching { LocalDate.parse(value) }.getOrElse { throw HolidayFormatException(line) }
}
