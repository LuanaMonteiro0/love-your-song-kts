package com.loveyoursong.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

class LrcTest {

    @Test
    fun basicSyncedLrc() {
        val lyrics = LrcParser.parse(
            "[ti:Evidências]\n" +
                "[ar:Chitãozinho & Xororó]\n" +
                "[length:05:12]\n" +
                "[00:12.50]Quando eu digo que deixei de te amar\n" +
                "[00:18.03]É porque eu te amo demais\n"
        )
        assertTrue(lyrics.synced)
        assertEquals("Evidências", lyrics.title)
        assertEquals("Chitãozinho & Xororó", lyrics.artist)
        assertEquals("05:12", lyrics.meta("length"))
        assertEquals(listOf(12500, 18030), lyrics.lines.map { it.startMs })
        assertEquals("Quando eu digo que deixei de te amar", lyrics.lines[0].text)
        assertEquals(2, lyrics.timedCount)
    }

    @Test
    fun allTimestampFormats() {
        val lyrics = LrcParser.parse(
            "[00:01]um\n[00:02.5]dois\n[00:03.25]três\n[00:04.250]quatro\n[01:02:34]cinco\n"
        )
        assertEquals(listOf(1000, 2500, 3250, 4250, 62340), lyrics.lines.map { it.startMs })
    }

    @Test
    fun sortedByTimeAndMultipleTimestampsSplitLines() {
        val lyrics = LrcParser.parse(
            "[00:20.00]refrão\n[00:10.00][01:00.00]outra vez\n[00:15.00]meio\n"
        )
        assertEquals(listOf("outra vez", "meio", "refrão", "outra vez"), lyrics.lines.map { it.text })
        assertEquals(listOf(10000, 15000, 20000, 60000), lyrics.lines.map { it.startMs })
    }

    @Test
    fun offsetPositiveAnticipatesAndNegativeDelays() {
        val early = LrcParser.parse("[offset:500]\n[00:10.00]oi\n[00:00.20]início\n")
        assertEquals(listOf(0, 9500), early.lines.map { it.startMs })
        assertEquals(500, early.offsetMs)
        val late = LrcParser.parse("[offset:-250]\n[00:10.00]oi\n")
        assertEquals(10250, late.lines[0].startMs)
    }

    @Test
    fun offsetDeclaredAfterVerses() {
        val lyrics = LrcParser.parse("[00:10.00]oi\n[offset:1000]\n")
        assertEquals(9000, lyrics.lines[0].startMs)
    }

    @Test
    fun activeIndexAndLineEnd() {
        val lyrics = LrcParser.parse("[00:05.00]a\n[00:10.00]b\n[00:20.00]c\n")
        assertEquals(-1, lyrics.activeIndex(0))
        assertEquals(-1, lyrics.activeIndex(4999))
        assertEquals(0, lyrics.activeIndex(5000))
        assertEquals(0, lyrics.activeIndex(9999))
        assertEquals(1, lyrics.activeIndex(10000))
        assertEquals(2, lyrics.activeIndex(25000))
        assertEquals(10000L, lyrics.lineEndMs(0))
        assertNull(lyrics.lineEndMs(2))
        assertEquals(45000L, lyrics.lineEndMs(2, 45000L))
        assertEquals(10000, lyrics.lineStartMs(1))
        assertNull(lyrics.lineStartMs(99))
    }

    @Test
    fun unsyncedLyrics() {
        val lyrics = LrcParser.parse("[ti:Canção]\nPrimeira linha\n\nSegunda linha\n")
        assertFalse(lyrics.synced)
        assertEquals(listOf("Primeira linha", "Segunda linha"), lyrics.lines.map { it.text })
        assertTrue(lyrics.lines.all { it.startMs == null })
        assertEquals(-1, lyrics.activeIndex(5000))
        assertEquals(0, lyrics.timedCount)
    }

    @Test
    fun enhancedWordTimings() {
        val lyrics = LrcParser.parse("[00:10.00]<00:10.00>Olá <00:10.60>meu <00:11.20>amor\n")
        val line = lyrics.lines[0]
        assertEquals(10000, line.startMs)
        assertEquals("Olá meu amor", line.text)
        assertTrue(line.hasWordTiming)
        assertEquals(listOf("Olá ", "meu ", "amor"), line.words.map { it.text })
        assertEquals(listOf(10000, 10600, 11200), line.words.map { it.startMs })
    }

    @Test
    fun enhancedWordTimingsRespectOffsetAndMultipleStampsDropWords() {
        val lyric = LrcParser.parse("[offset:1000]\n[00:02.00]<00:02.00>bom <00:02.50>dia\n")
        val line = lyric.lines[0]
        assertEquals(1000, line.startMs)
        assertEquals(listOf(Word("bom ", 1000), Word("dia", 1500)), line.words)

        val repeated = LrcParser.parse("[00:02.00][00:04.00]<00:02.00>bom <00:02.50>dia\n")
        assertEquals(listOf(false, false), repeated.lines.map { it.hasWordTiming })
        assertEquals(listOf("bom dia", "bom dia"), repeated.lines.map { it.text })
    }

    @Test
    fun emptyTimedLinesSkippedAndUnknownTagsKept() {
        val lyrics = LrcParser.parse("[by:Alguém]\n[re:player]\n[00:05.00]\n[00:06.00]oi\n")
        assertEquals("Alguém", lyrics.meta("by"))
        assertEquals("player", lyrics.meta("re"))
        assertEquals(listOf("oi"), lyrics.lines.map { it.text })
    }

    @Test
    fun decodeEncodingsAndBom() {
        val text = "[ti:Coração]\n[00:01.00]Não sei\n"
        val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray(StandardCharsets.UTF_8)
        assertEquals(text, LrcParser.decodeBytes(utf8Bom))
        assertEquals(text, LrcParser.decodeBytes(text.toByteArray(StandardCharsets.UTF_16)))
        assertEquals(text, LrcParser.decodeBytes(text.toByteArray(Charset.forName("windows-1252"))))
        assertEquals("", LrcParser.decodeBytes(ByteArray(0)))
    }

    @Test
    fun kindDetection() {
        assertEquals("synced", LrcParser.kind(LrcParser.parse("[00:01.00]oi\n")))
        assertEquals("plain", LrcParser.kind(LrcParser.parse("só texto\n")))
        assertEquals("none", LrcParser.kind(LrcParser.parse("[ti:x]\n")))
        assertEquals("none", LrcParser.kind(null))
    }
}
