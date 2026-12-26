package com.loveyoursong.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class EmbeddedLyricsTest {

    private fun syncSafe(value: Int): ByteArray = byteArrayOf(
        ((value shr 21) and 0x7F).toByte(),
        ((value shr 14) and 0x7F).toByte(),
        ((value shr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )

    private fun le32(value: Int): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 24) and 0xFF).toByte(),
    )

    private fun be32(value: Int): ByteArray = byteArrayOf(
        ((value shr 24) and 0xFF).toByte(),
        ((value shr 16) and 0xFF).toByte(),
        ((value shr 8) and 0xFF).toByte(),
        (value and 0xFF).toByte(),
    )

    private fun id3(frames: ByteArray, version: Int = 4): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("ID3".toByteArray(StandardCharsets.ISO_8859_1))
        out.write(byteArrayOf(version.toByte(), 0, 0))
        out.write(syncSafe(frames.size))
        out.write(frames)
        return out.toByteArray()
    }

    private fun frame(id: String, payload: ByteArray, version: Int = 4): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(id.toByteArray(StandardCharsets.ISO_8859_1))
        out.write(if (version >= 4) syncSafe(payload.size) else be32(payload.size))
        out.write(byteArrayOf(0, 0))
        out.write(payload)
        return out.toByteArray()
    }

    @Test
    fun parsesId3UsltPlainLyrics() {
        val payload = ByteArrayOutputStream().apply {
            write(3) // UTF-8
            write("por".toByteArray(StandardCharsets.ISO_8859_1))
            write(0) // descritor vazio
            write("Primeira linha\nSegunda linha".toByteArray(StandardCharsets.UTF_8))
        }.toByteArray()
        val lyrics = EmbeddedLyrics.parse(id3(frame("USLT", payload)))
        assertNotNull(lyrics)
        assertEquals(listOf("Primeira linha", "Segunda linha"), lyrics!!.lines.map { it.text })
        assertEquals(false, lyrics.synced)
    }

    @Test
    fun parsesId3SyltAsSyncedLyrics() {
        val payload = ByteArrayOutputStream().apply {
            write(3) // UTF-8
            write("por".toByteArray(StandardCharsets.ISO_8859_1))
            write(2) // timestamp em milissegundos
            write(0) // descritor vazio
            write("Linha um".toByteArray(StandardCharsets.UTF_8)); write(0)
            write(be32(1000))
            write("Linha dois".toByteArray(StandardCharsets.UTF_8)); write(0)
            write(be32(2500))
        }.toByteArray()
        val lyrics = EmbeddedLyrics.parse(id3(frame("SYLT", payload)))
        assertNotNull(lyrics)
        assertTrue(lyrics!!.synced)
        assertEquals(2, lyrics.timedCount)
        assertEquals("Linha um", lyrics.lines[0].text)
        assertEquals(1000, lyrics.lines[0].startMs)
    }

    @Test
    fun parsesFlacVorbisCommentLyrics() {
        val vendor = "app".toByteArray(StandardCharsets.UTF_8)
        val comments = listOf("ARTIST=Alguém", "LYRICS=Refrão do arquivo\nOutra linha")
        val payload = ByteArrayOutputStream().apply {
            write(le32(vendor.size)); write(vendor)
            write(le32(comments.size))
            comments.forEach { c ->
                val bytes = c.toByteArray(StandardCharsets.UTF_8)
                write(le32(bytes.size)); write(bytes)
            }
        }.toByteArray()
        val out = ByteArrayOutputStream().apply {
            write("fLaC".toByteArray(StandardCharsets.ISO_8859_1))
            write(0x84) // último bloco, tipo 4 (VORBIS_COMMENT)
            write((payload.size shr 16) and 0xFF)
            write((payload.size shr 8) and 0xFF)
            write(payload.size and 0xFF)
            write(payload)
        }.toByteArray()
        val lyrics = EmbeddedLyrics.parse(out)
        assertNotNull(lyrics)
        assertEquals(listOf("Refrão do arquivo", "Outra linha"), lyrics!!.lines.map { it.text })
    }

    @Test
    fun parsesMp4CopyrightLyricsAtom() {
        val text = "Letra embutida no MP4".toByteArray(StandardCharsets.UTF_8)
        val dataAtom = ByteArrayOutputStream().apply {
            write(be32(16 + text.size))
            write("data".toByteArray(StandardCharsets.ISO_8859_1))
            write(be32(1))
            write(be32(0))
            write(text)
        }.toByteArray()
        val lyricAtom = ByteArrayOutputStream().apply {
            write(be32(8 + dataAtom.size))
            write(byteArrayOf(0xA9.toByte(), 'l'.code.toByte(), 'y'.code.toByte(), 'r'.code.toByte()))
            write(dataAtom)
        }.toByteArray()
        val file = ByteArrayOutputStream().apply {
            write(be32(8 + lyricAtom.size))
            write("moov".toByteArray(StandardCharsets.ISO_8859_1))
            write(lyricAtom)
        }.toByteArray()
        val lyrics = EmbeddedLyrics.parse(file)
        assertNotNull(lyrics)
        assertEquals(listOf("Letra embutida no MP4"), lyrics!!.lines.map { it.text })
    }

    @Test
    fun genericVorbisLikeAndInvalidInput() {
        val og = "OggS\u0000\u0000LYRICS=Linha generica um\nLinha generica dois\u0000fim".toByteArray(StandardCharsets.ISO_8859_1)
        val lyrics = EmbeddedLyrics.parse(og)
        assertNotNull(lyrics)
        assertEquals("Linha generica um", lyrics!!.lines.first().text)
        assertNull(EmbeddedLyrics.parse(ByteArray(0)))
        assertNull(EmbeddedLyrics.parse("sem letra nenhuma".toByteArray()))
    }
}
