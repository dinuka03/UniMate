package com.unimate.app.domain.timetable

import java.io.InputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import kotlin.math.abs

interface TimetableParser {
    fun parse(input: InputStream, fileName: String, check: () -> Unit = {}, progress: (Int,Int) -> Unit = { _,_ -> }): ScheduleDraft
}

class GridTimetableParser : TimetableParser {
    override fun parse(input: InputStream, fileName: String, check: () -> Unit, progress: (Int,Int) -> Unit): ScheduleDraft {
        val sheets = PdfLayout(check).read(input,progress)
        return interpret(sheets,fileName,check)
    }

    internal fun interpret(sheets: List<Sheet>, fileName: String, check: () -> Unit = {}): ScheduleDraft {
        val words = sheets.flatMap { it.words }
        val lines = words.map { it.text.trim() }
        require(sheets.all { it.words.size.toLong() * (it.words.size + it.boxes.size) <= 16_000_000 }) {
            "Page layout is too complex. Use manual entry."
        }
        val modules = sheets.flatMap { moduleRows(it, check) }.toMap()
        val rules = mutableListOf<SessionRule>()
        val warnings = linkedSetOf<String>()
        for (sheet in sheets) {
            check()
            val days = sheet.words.mapNotNull { mark ->
                DayOfWeek.entries.find { it.name.equals(mark.text,true) || it.name.take(3).equals(mark.text,true) }?.let { mark to it }
            }
            val times = sheet.words.mapNotNull { mark -> range.matchEntire(mark.text)?.let { mark to
                (clock(it.groupValues[1]) to clock(it.groupValues[2])) } }
            if (days.isEmpty() || times.isEmpty()) continue
            val verticalDays = days.maxOf { it.first.y } - days.minOf { it.first.y } >
                days.maxOf { it.first.x } - days.minOf { it.first.x }
            val online = sheet.words.firstOrNull { it.text.equals("Online",true) }?.let { legend ->
                sheet.boxes.filter { it.color !in setOf(0,0xffffff) && legend.y in it.top..it.bottom &&
                    it.right <= legend.x+1 && legend.x-it.right < 12 }.maxByOrNull { it.right }?.color
            }
            val grid = Grid(sheet)
            val roomHeader = sheet.words.firstOrNull { it.text.contains("room",true) && it.text.contains("allocation",true) }
            val rooms = if (roomHeader == null) emptyMap() else sheet.boxes.filter {
                it.top > roomHeader.y && it.right-it.left > 5 && it.bottom-it.top > 4 && it.color !in setOf(0,0xffffff)
            }.mapNotNull { box ->
                val label = sheet.words.filter { it.y in box.top..box.bottom && it.x >= box.right-0.5 }
                    .minByOrNull { it.x } ?: return@mapNotNull null
                val labelCell = grid.cell(label)
                if (label.x-box.right > 4 && (labelCell == null || abs(labelCell.left-box.right)>1.5))
                    return@mapNotNull null
                box.color to label.text
            }.groupBy({it.first},{it.second}).mapValues { it.value.distinct().singleOrNull() }
            for (word in sheet.words) {
                check()
                val m = session.matchEntire(word.text) ?: continue
                val cell = grid.cell(word) ?: continue
                val day = days.singleOrNull { (pos,_) ->
                    val header = grid.cell(pos)
                    if (verticalDays) header?.let { word.y in it.top..it.bottom } ?: (pos.y in cell.top..cell.bottom)
                    else header?.let { word.x in it.left..it.right } ?: (pos.x in cell.left..cell.right)
                } ?: continue
                val slots = times.filter { (pos,_) -> if (verticalDays) pos.x in cell.left..cell.right else pos.y in cell.top..cell.bottom }
                    .sortedBy { if (verticalDays) it.first.x else it.first.y }
                if (slots.isEmpty()) continue
                val content = sheet.words.filter { cell.contains(it.x+0.3,it.y-0.6) }.map { it.text }
                val code = m.groupValues[1].uppercase()
                val module = modules[code]
                val group = Regex("""(?i)\b(?:G\d+|Group\s+[\w-]+)\b""").find(content.joinToString(" "))?.value.orEmpty()
                val color = sheet.boxes.lastOrNull { it.color !in setOf(0,0xffffff) && it.contains(word.x+1,word.y-1) }?.color
                val mode = when {
                    content.any { it.equals("online",true) } || online != null && color == online -> Delivery.Online
                    content.any { it.equals("physical",true) } || rooms[color] != null -> Delivery.Physical
                    else -> Delivery.Unknown
                }
                val kind = when (m.groupValues[2].uppercase()) {
                    "L","LAB" -> Kind.Lab
                    "T","TUT","TUTORIAL" -> Kind.Tutorial
                    "LECTURE","LEC" -> Kind.Lecture
                    else -> Kind.Unknown
                }
                rules.add(SessionRule(code=code,title=module?.title.orEmpty(),credits=module?.credits.orEmpty(),
                    lecturer=module?.lecturer.orEmpty(),weekday=day.second.value,start=slots.first().second.first,
                    end=slots.last().second.second,groupName=group,kind=kind,mode=mode,room=if(mode==Delivery.Online) "" else rooms[color].orEmpty(),
                    cycle=if (content.any { alternating.containsMatchIn(it) }) Cycle.Fortnightly else Cycle.Weekly,
                    notes=content.filter { it != word.text && !session.matches(it) && it != group }.joinToString(" ")))
            }
        }
        if (rules.isEmpty()) warnings.add("No supported ruled timetable found. Add sessions manually.")
        if (rules.any { it.kind == Kind.Unknown || it.mode == Delivery.Unknown || it.room.isBlank() })
            warnings.add("Review unlabelled session types, delivery modes and rooms against the source.")
        if (rules.any { it.cycle == Cycle.Fortnightly }) warnings.add("Choose an occurrence date for each alternating session. Confirm which lab runs first.")
        val dates = lines.firstNotNullOfOrNull { period.find(it) }
        fun parseDate(s: String?) = runCatching { LocalDate.parse(s,DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT)).toString() }.getOrDefault("")
        val name = lines.firstOrNull { it.contains("semester",true) && !it.contains("start",true) }.orEmpty()
        return ScheduleDraft(name=name,institution=lines.firstOrNull { it.contains("university",true) }.orEmpty(),
            faculty=lines.firstOrNull { it.contains("faculty",true) && !it.contains('(') }.orEmpty(),
            batch=Regex("""(?i)\b(?:B\d{2,4}|batch\s+[\w-]+)\b""").find(name)?.value.orEmpty(),
            year=lines.firstOrNull { it.contains("academic year",true) }.orEmpty(),
            start=parseDate(dates?.groupValues?.get(1)),end=parseDate(dates?.groupValues?.get(2)),source=fileName,
            versionLabel=Regex("""(?i)(?:version\s*|v)(\d+(?:[._]\d+)*)""").find(fileName)?.value.orEmpty(),
            rules=rules.sortedWith(compareBy({it.weekday},{it.start},{it.code})),warnings=warnings.toList())
    }

    private data class Module(val title: String,val credits: String,val lecturer: String)
    private fun moduleRows(sheet: Sheet, check: () -> Unit): List<Pair<String,Module>> {
        val header = sheet.words.firstOrNull { it.text.equals("Module Title",true) || it.text.equals("Module Name",true) } ?: return emptyList()
        val grid = Grid(sheet)
        fun column(label: String) = sheet.words.firstOrNull { it.text.contains(label,true) && abs(it.y-header.y)<15 }
        val credits = column("Credits")
        val lecturer = column("Lecturer")
        val codeHeader = column("Code") ?: return emptyList()
        val codeColumn = grid.cell(codeHeader) ?: return emptyList()
        return sheet.words.filter { codeOnly.matches(it.text) && it.y > header.y && it.x in codeColumn.left..codeColumn.right }.map { word ->
            check()
            fun value(column: Mark?): String {
                if (column == null) return ""
                val cell = grid.cell(Mark(column.x,word.y,"")) ?: return ""
                return sheet.words.filter { cell.contains(it.x+0.4,it.y-0.8) }.sortedBy { it.y }.joinToString(" ") { it.text }
            }
            word.text.uppercase() to Module(value(header),value(credits),value(lecturer))
        }
    }
    private class Grid(val sheet: Sheet) {
        val horizontal = sheet.boxes.filter { it.bottom-it.top <= 2 && it.right-it.left > 3 }
        val vertical = sheet.boxes.filter { it.right-it.left <= 2 && it.bottom-it.top > 3 }
        fun cell(mark: Mark): Box? {
            val x = mark.x + 0.5
            val y = mark.y - 1.0
            var left = Double.NEGATIVE_INFINITY
            var right = Double.POSITIVE_INFINITY
            var top = Double.NEGATIVE_INFINITY
            var bottom = Double.POSITIVE_INFINITY
            for (edge in vertical) {
                if (y !in edge.top..edge.bottom) continue
                if (edge.left < x) left = maxOf(left, edge.left)
                if (edge.left > x) right = minOf(right, edge.left)
            }
            for (edge in horizontal) {
                if (x !in edge.left..edge.right) continue
                if (edge.top < y) top = maxOf(top, edge.top)
                if (edge.top > y) bottom = minOf(bottom, edge.top)
            }
            return if (left.isFinite() && right.isFinite() && top.isFinite() && bottom.isFinite()) Box(left,top,right,bottom,0)
            else sheet.boxes.firstOrNull { it.contains(x,y) && it.right-it.left>3 && it.bottom-it.top>3 }
        }
    }
    companion object {
        private val codeOnly = Regex("""(?i)[A-Z]{2,5}\d{3,5}""")
        private val session = Regex("""(?i)([A-Z]{2,5}\d{3,5})(?:\s+(L|LAB|T|TUT|TUTORIAL|LECTURE|LEC))?\s*/?""")
        private val range = Regex("""(\d{1,2}[:.]\d{2})\s*[-–—]\s*(\d{1,2}[:.]\d{2})""")
        private val period = Regex("""(\d{1,2}/\d{1,2}/\d{4})\s*[-–—]\s*(\d{1,2}/\d{1,2}/\d{4})""")
        private val alternating = Regex("every other week|alternat|fortnight",RegexOption.IGNORE_CASE)
        private fun clock(s: String) = s.replace('.',':').padStart(5,'0')
    }
}
