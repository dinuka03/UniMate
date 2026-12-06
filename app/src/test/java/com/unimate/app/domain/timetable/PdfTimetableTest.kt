package com.unimate.app.domain.timetable

import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class PdfTimetableTest {
    private val parser=GridTimetableParser()
    private fun text(x: Int,y: Int,value: String)="BT /F1 10 Tf 1 0 0 1 $x $y Tm ($value) Tj ET\n"
    private fun pdf(content: String): ByteArray {
        val page="<< /Type /Page /Contents 2 0 R >>"
        return "%PDF-1.4\n1 0 obj\n$page\nendobj\n2 0 obj\n<< /Length ${content.length} >>\nstream\n${content}endstream\nendobj\n%%EOF".toByteArray()
    }
    @Test fun actualPdfOperatorsPreserveMergedTimeSlots() {
        val content=buildString {
            for(x in listOf(0,100,200)) append("$x 0 m $x 100 l S\n")
            for(y in listOf(0,80,100)) append("0 $y m 200 $y l S\n")
            append("0 40 m 100 40 l S\n")
            append(text(110,85,"Monday"))
            append(text(5,60,"08:00 - 09:00"))
            append(text(5,20,"09:00 - 10:00"))
            append(text(120,50,"CS1234 L"))
        }
        val rule=parser.parse(ByteArrayInputStream(pdf(content)),"sample.pdf").rules.single()
        assertEquals("08:00",rule.start)
        assertEquals("10:00",rule.end)
        assertEquals(Kind.Lab,rule.kind)
        assertEquals("",rule.room)
        assertEquals(Delivery.Unknown,rule.mode)
    }
    @Test fun adjacentSubcolumnsInheritTheSpanningWeekdayAndKeepTheirOwnGroups() {
        val content=buildString {
            for(x in listOf(0,100,300)) append("$x 0 m $x 140 l S\n")
            for(y in listOf(0,110,140)) append("0 $y m 300 $y l S\n")
            append("200 0 m 200 110 l S\n")
            append("0 55 m 100 55 l S\n")
            append("0.1 0.8 0.9 rg 201 1 98 108 re f 310 25 12 15 re f\n")
            append(text(140,120,"Wednesday"))
            append(text(15,85,"08:00 - 09:00"))
            append(text(15,30,"09:00 - 10:00"))
            append(text(140,90,"CS1234"))
            append(text(140,65,"G1"))
            append(text(240,90,"CS1234"))
            append(text(240,65,"G2"))
            append(text(325,30,"Online"))
        }
        val rows=parser.parse(pdf(content).inputStream(),"grid.pdf").rules.associateBy { it.groupName }
        assertEquals(setOf("G1","G2"),rows.keys)
        assertTrue(rows.values.all { it.weekday==3 && it.start=="08:00" && it.end=="10:00" })
        assertEquals(Delivery.Online,rows.getValue("G2").mode)
        assertEquals(Delivery.Unknown,rows.getValue("G1").mode)
    }

    @Test fun transposedGridReadsDayRowsAndTimeColumns() {
        val marks=listOf(Mark(5.0,35.0,"Tuesday"),Mark(55.0,8.0,"10:00 - 11:00"),Mark(60.0,35.0,"ZZ1234 T"),
            Mark(5.0,65.0,"Thursday"))
        val boxes=listOf(0,45,100).map { Box(it.toDouble(),0.0,it.toDouble(),80.0,0) }+
            listOf(0,20,50,80).map { Box(0.0,it.toDouble(),100.0,it.toDouble(),0) }
        val row=parser.interpret(listOf(Sheet(marks,boxes)),"x").rules.single()
        assertEquals(2,row.weekday)
        assertEquals(Kind.Tutorial,row.kind)
    }
    @Test fun invalidEncryptedAndOversizedDocumentsAreRejected() {
        val encrypted = pdf("").decodeToString()
            .replace("%%EOF","trailer\n<< /Encrypt 3 0 R >>\n%%EOF").encodeToByteArray()
        val invalid = mapOf("Invalid signature" to "not PDF".toByteArray(), "Encrypted trailer" to encrypted,
            "Oversized input" to ByteArray(8*1024*1024+1))
        invalid.forEach { (label, bytes) ->
            assertTrue(label, runCatching { parser.parse(bytes.inputStream(),"test.pdf") }.isFailure)
        }
    }
    @Test fun validatesStreamExtentAndIndirection() {
        val clean = pdf("BT ET\n").toString(Charsets.ISO_8859_1)
        val tests = listOf(
            clean.replace("/Length 6", "/Length 1"),
            clean.replace("/Length 6", "/Length 3 0 R"),
            clean.replace("/Length 6", "/Length 6 /Filter [/FlateDecode /Unsupported]"),
            clean.replace("/Length 6", "/Length 6 /Filter /FlateDecode"),
            clean.replace("/Contents 2 0 R", "/Contents 14 0 R"),
        )
        tests.forEachIndexed { index, body ->
            assertTrue("Invalid stream case $index", runCatching {
                parser.parse(body.byteInputStream(Charsets.ISO_8859_1), "fixture.pdf")
            }.isFailure)
        }
    }

    @Test fun rejectsDecodedPagesAboveLimitAndDocumentsWithMoreThan24Pages() {
        val zipped = java.io.ByteArrayOutputStream().also { output ->
            java.util.zip.DeflaterOutputStream(output).use { it.write(ByteArray(4_000_001)) }
        }.toByteArray()
        val oversized = ("%PDF-1.4\n1 0 obj\n<< /Type /Page /Contents 2 0 R >>\nendobj\n" +
            "2 0 obj\n<< /Length ${zipped.size} /Filter /FlateDecode >>\nstream\n").toByteArray() +
            zipped + "\nendstream\nendobj\n%%EOF".toByteArray()
        assertTrue(runCatching { parser.parse(oversized.inputStream(), "fixture.pdf") }.isFailure)
        val many = buildString {
            append("%PDF-1.4\n")
            repeat(25) { append("${it+1} 0 obj\n<< /Type /Page >>\nendobj\n") }
            append("%%EOF")
        }
        assertTrue(runCatching { parser.parse(many.byteInputStream(), "fixture.pdf") }.isFailure)
    }

    @Test fun imageOnlyPageOffersManualReview() {
        val draft=parser.parse(pdf("").inputStream(),"scan.pdf")
        assertTrue(draft.rules.isEmpty())
        assertTrue(draft.warnings.any { it.contains("manually") })
    }
    @Test fun cancellationPropagatesBeforeAnyActivation() {
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            parser.parse(pdf("").inputStream(),"test.pdf",{throw java.util.concurrent.CancellationException()})
        }
    }
}
