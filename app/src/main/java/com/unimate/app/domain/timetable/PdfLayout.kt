package com.unimate.app.domain.timetable

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.InflaterInputStream
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class Mark(val x: Double, val y: Double, val text: String)
internal data class Box(val left: Double, val top: Double, val right: Double, val bottom: Double, val color: Int) {
    fun contains(x: Double, y: Double) = x in left..right && y in top..bottom
}
internal data class Sheet(val words: List<Mark>, val boxes: List<Box>)

private fun InputStream.limited(limit: Int, check: () -> Unit): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        check()
        val size = read(buffer)
        if (size < 0) break
        require(output.size() + size <= limit) { "Document exceeds the import limit." }
        output.write(buffer, 0, size)
    }
    return output.toByteArray()
}

private val reference = Regex("""(\d+)\s+\d+\s+R\b""")
private fun String.ref(key: String) = Regex("/" + key + """\s+(\d+)\s+\d+\s+R\b""").find(this)?.groupValues?.get(1)?.toIntOrNull()
private data class PdfObject(val header: String, val data: Int, val end: Int)
private val explicitLength = Regex("""/Length\s+(\d+)\b""")
private val flateOnly = Regex("""/Filter\s*(?:/FlateDecode\b|\[\s*/FlateDecode\s*])""")
private val latin = Charsets.ISO_8859_1

/** Classic indirect objects and bounded, unfiltered or Flate-compressed vector/text streams. */
internal class PdfLayout(private val check: () -> Unit) {
    fun read(input: InputStream, progress: (Int, Int) -> Unit): List<Sheet> {
        val bytes = input.limited(8 * 1024 * 1024, check)
        val file = bytes.toString(latin)
        require(file.startsWith("%PDF-") && file.contains("%%EOF")) { "Invalid or incomplete PDF." }
        require(!Regex("""/Encrypt\b""").containsMatchIn(file)) { "Encrypted PDFs need manual entry." }
        val objects = mutableMapOf<Int, PdfObject>()
        val start = Regex("""(?m)^[ \t]*(\d+) +\d+ +obj\b""")
        val streamStart = Regex("""\bstream(?:\r\n|\n|\r)""")
        var cursor = 0
        var declarations = 0
        while (true) {
            check()
            val m = start.find(file,cursor) ?: break
            val end = file.indexOf("endobj",m.range.last + 1)
            require(end >= 0 && ++declarations <= 10_000) { "Unsupported PDF object structure." }
            val body = file.substring(m.range.last + 1,end)
            val stream = streamStart.find(body)
            objects[m.groupValues[1].toInt()] = PdfObject(body.substring(0,stream?.range?.first ?: body.length),
                stream?.let { m.range.last + 2 + it.range.last } ?: -1, end)
            cursor = end + 6
        }
        var total = 0
        fun stream(id: Int): String {
            val obj = requireNotNull(objects[id]) { "Missing PDF object." }
            val linkedLength = obj.header.ref("Length")
            val length = if (linkedLength != null) objects[linkedLength]?.header?.trim()?.toIntOrNull()
                else explicitLength.find(obj.header)?.groupValues?.get(1)?.toIntOrNull()
            require(length != null && obj.data >= 0 && length in 0..(obj.end - obj.data)) { "Invalid PDF stream length." }
            var boundary = obj.data + length
            if (file.getOrNull(boundary) == '\r') boundary++
            if (file.getOrNull(boundary) == '\n') boundary++
            require(boundary + "endstream".length <= obj.end && file.startsWith("endstream", boundary)) {
                "Invalid PDF stream boundary."
            }
            val source = ByteArrayInputStream(bytes, obj.data, length)
            val decoded = when {
                "/Filter" !in obj.header -> source
                flateOnly.containsMatchIn(obj.header) && "/DecodeParms" !in obj.header -> InflaterInputStream(source)
                else -> error("Unsupported PDF stream encoding. Use manual entry.")
            }.use { it.limited(minOf(4_000_000,12_000_000-total),check) }
            total += decoded.size
            return decoded.toString(latin)
        }
        val pages = objects.values.filter { Regex("""/Type\s*/Page\b""").containsMatchIn(it.header) }
        require(pages.size in 1..24) { "Use a classic PDF with 1 to 24 pages, or enter sessions manually." }
        val maps = mutableMapOf<Int,Map<String,String>>()
        val widthMaps = mutableMapOf<Int, Map<Int, Double>>()
        var mappedGlyphs = 0
        return pages.mapIndexed { index, page ->
            progress(index+1,pages.size)
            val resources = page.header.ref("Resources")?.let { objects[it]?.header } ?: page.header
            val fontDefs = resources.ref("Font")?.let { objects[it]?.header } ?: resources
            val widths = mutableMapOf<String,Map<Int,Double>>()
            val fonts = Regex("""/([\w.+-]+)\s+(\d+)\s+\d+\s+R""").findAll(fontDefs).mapNotNull { entry ->
                val font = objects[entry.groupValues[2].toInt()] ?: return@mapNotNull null
                check()
                val widthId = font.header.ref("W")
                if (widthId != null) widths[entry.groupValues[1]] = widthMaps.getOrPut(widthId) {
                    val widthData = objects[widthId]?.header.orEmpty()
                    buildMap {
                        for (m in Regex("""(\d+)\s+(\d+)\s+(\d+(?:\.\d+)?)""").findAll(widthData)) {
                            check()
                            val lo = m.groupValues[1].toInt()
                            val hi = m.groupValues[2].toInt()
                            require(hi-lo in 0..4096 && size+hi-lo < 65_536)
                            mappedGlyphs += hi - lo + 1
                            require(mappedGlyphs <= 262_144) { "Document font data is too complex." }
                            for (glyph in lo..hi) put(glyph, m.groupValues[3].toDouble())
                        }
                    }
                }
                val unicode = font.header.ref("ToUnicode") ?: return@mapNotNull null
                entry.groupValues[1] to maps.getOrPut(unicode) {
                    unicodeMap(stream(unicode), check).also {
                        mappedGlyphs += it.size
                        require(mappedGlyphs <= 262_144) { "Document font data is too complex." }
                    }
                }
            }.toMap()
            val contents = Regex("""/Contents\s*(\[[^\]]*]|\d+\s+\d+\s+R)""").find(page.header)?.groupValues?.get(1).orEmpty()
            val graphics = PageGraphics(fonts,widths,check)
            reference.findAll(contents).forEach { graphics.consume(stream(it.groupValues[1].toInt())) }
            Sheet(graphics.words,graphics.boxes)
        }
    }
}

private fun unicodeMap(data: String, check: () -> Unit): Map<String,String> {
    val map = mutableMapOf<String,String>()
    fun decode(hex: String) = hex.chunked(4).map { it.toInt(16).toChar() }.joinToString("")
    val hex = "<([0-9a-fA-F]{1,16})>"
    for (block in Regex("""beginbfchar([\s\S]*?)endbfchar""").findAll(data))
        for (m in Regex("$hex\\s*$hex").findAll(block.groupValues[1])) {
            check()
            require(map.size < 65_536) { "Font map too large." }
            map[m.groupValues[1].uppercase()] = decode(m.groupValues[2])
        }
    for (block in Regex("""beginbfrange([\s\S]*?)endbfrange""").findAll(data))
        for (m in Regex("$hex\\s*$hex\\s*$hex").findAll(block.groupValues[1])) {
            check()
            val (lo,hi,dest) = m.destructured
            val first = lo.toInt(16)
            val last = hi.toInt(16)
            require(last-first in 0..4096 && map.size + last-first < 65536) { "Font map too large." }
            for (i in first..last) map[i.toString(16).uppercase().padStart(lo.length,'0')] = (dest.toInt(16)+i-first).toChar().toString()
        }
    return map
}

private data class Matrix(val a: Double=1.0,val b: Double=0.0,val c: Double=0.0,val d: Double=1.0,val e: Double=0.0,val f: Double=0.0) {
    fun x(x: Double,y: Double) = a*x+c*y+e
    fun y(x: Double,y: Double) = b*x+d*y+f
    fun times(n: Matrix) = Matrix(a*n.a+c*n.b,b*n.a+d*n.b,a*n.c+c*n.d,b*n.c+d*n.d,x(n.e,n.f),y(n.e,n.f))
}
private data class Graphics(val matrix: Matrix=Matrix(),val color: Int=0)
private class PageGraphics(val fonts: Map<String, Map<String,String>>, val widths: Map<String,Map<Int,Double>>, val check: () -> Unit) {
    val words = mutableListOf<Mark>()
    val boxes = mutableListOf<Box>()
    private var state = Graphics()
    private val stack = ArrayDeque<Graphics>()
    private var text = Matrix()
    private var font = ""
    private var size = 10.0
    private val path = mutableListOf<Pair<Double,Double>>()
    private val parts = mutableListOf<Box>()
    private fun point(x: Double,y: Double) { path.add(state.matrix.x(x,y) to -state.matrix.y(x,y)) }
    private fun closePath() {
        if (path.size in 2..5) {
            parts.add(Box(path.minOf { it.first },path.minOf { it.second },path.maxOf { it.first },path.maxOf { it.second },state.color))
        }
        path.clear()
    }
    private fun decode(token: String): String {
        if (token.startsWith("(")) return token.drop(1).dropLast(1).replace(Regex("""\\([()\\])"""),"$1")
        val hex = token.drop(1).dropLast(1).filterNot(Char::isWhitespace).uppercase()
        val map = fonts[font].orEmpty()
        val width = map.keys.firstOrNull()?.length ?: 2
        return hex.chunked(width).joinToString("") { map[it] ?: if (map.isEmpty()) it.toInt(16).toChar().toString() else "�" }
    }
    fun consume(data: String) {
        val operands = mutableListOf<String>()
        var count = 0
        for (match in tokens.findAll(data)) {
            if (++count % 512 == 0) check()
            require(count <= 300000 && operands.size < 16000 && parts.size < 20000 && path.size < 20000 &&
                boxes.size < 30000 && words.size < 10000 && stack.size < 128) { "Page is too complex." }
            val op = match.value
            if (op.startsWith("%")) continue
            if (op.first() !in 'A'..'Z' && op.first() !in 'a'..'z' && op != "'" && op != "\"") {
                operands.add(op)
                continue
            }
            fun n(i: Int) = operands.getOrNull(i)?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
            fun matrix() = Matrix(n(0),n(1),n(2),n(3),n(4),n(5))
            fun channel(i: Int) = (n(i).coerceIn(0.0,1.0)*255).roundToInt()
            when (op) {
                "q" -> stack.addLast(state)
                "Q" -> state = stack.removeLastOrNull() ?: Graphics()
                "cm" -> state = state.copy(matrix=state.matrix.times(matrix()))
                "rg","RG" -> state = state.copy(color=(channel(0) shl 16) or (channel(1) shl 8) or channel(2))
                "g","G" -> state = state.copy(color=channel(0)*0x010101)
                "m" -> { closePath(); point(n(0),n(1)) }
                "l" -> point(n(0),n(1))
                "re" -> { closePath(); point(n(0),n(1)); point(n(0)+n(2),n(1)+n(3)); closePath() }
                "h" -> closePath()
                "S","s","f","f*","F","B","B*" -> { closePath(); boxes.addAll(parts); parts.clear() }
                "n" -> { path.clear(); parts.clear() }
                "BT" -> text = Matrix()
                "Tf" -> { font = operands.firstOrNull().orEmpty().removePrefix("/"); size = n(1) }
                "Tm" -> text = matrix()
                "Td","TD" -> text = text.times(Matrix(e=n(0),f=n(1)))
                "TJ","Tj" -> {
                    val pos = state.matrix.times(text)
                    val value = StringBuilder()
                    var offset = 0.0
                    var begin = 0.0
                    fun emit() {
                        if (value.isNotBlank() && abs(pos.b)<0.01)
                            words.add(Mark(pos.x(begin,0.0),-pos.y(begin,0.0),value.trim().toString()))
                        value.clear()
                    }
                    for (part in operands) {
                        val adjust = part.toDoubleOrNull()
                        if (adjust != null) {
                            if (adjust < -900 || adjust > 900) emit()
                            offset -= adjust * size / 1000
                        } else if (part.startsWith("<") || part.startsWith("(")) {
                            if (value.isEmpty()) begin = offset
                            val decoded = decode(part)
                            value.append(decoded)
                            val glyphWidth = fonts[font]?.keys?.firstOrNull()?.length ?: 2
                            val advance = if (part.startsWith("<")) part.drop(1).dropLast(1).filterNot(Char::isWhitespace)
                                .chunked(glyphWidth).sumOf { widths[font]?.get(it.toInt(16)) ?: 500.0 }
                                else 500.0 * decoded.length
                            offset += advance * size / 1000
                        }
                    }
                    emit()
                    text = text.times(Matrix(e=offset))
                }
            }
            operands.clear()
        }
    }
    companion object {
        private val tokens = Regex("""%[^\r\n]*|<[\da-fA-F\s]*>|\((?:\\.|[^()\\])*+\)|/[^\s/<>\[\]()]+|[\[\]]|[+-]?(?:\d+(?:\.\d*)?|\.\d+)|[A-Za-z]+\*?|['"]""")
    }
}
