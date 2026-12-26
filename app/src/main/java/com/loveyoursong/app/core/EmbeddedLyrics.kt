package com.loveyoursong.app.core

import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * Leitura de letras embutidas nas etiquetas dos arquivos de áudio, sem depender de bibliotecas externas:
 * MP3/ID3v2 (USLT e SYLT), FLAC/Ogg Vorbis (LYRICS/UNSYNCEDLYRICS), MP4/M4A (©lyr) e uma
 * heurística genérica para comentários Vorbis em OGG/OPUS. Devolve `Lyrics` já interpretadas pelo
 * LrcParser — se o texto tiver marcações de tempo, vira letra sincronizada automaticamente.
 */
object EmbeddedLyrics {

    fun parse(data: ByteArray): Lyrics? {
        if (data.isEmpty()) return null
        val fromId3 = runCatching { parseId3(data) }.getOrNull()
        if (!fromId3.isNullOrBlank()) toLyrics(fromId3, syncedLrc = false)?.let { return it }
        val fromFlac = runCatching { parseFlac(data) }.getOrNull()
        if (!fromFlac.isNullOrBlank()) toLyrics(fromFlac, syncedLrc = false)?.let { return it }
        val fromMp4 = runCatching { parseMp4(data) }.getOrNull()
        if (!fromMp4.isNullOrBlank()) toLyrics(fromMp4, syncedLrc = false)?.let { return it }
        val generic = runCatching { parseGeneric(data) }.getOrNull()
        if (!generic.isNullOrBlank()) toLyrics(generic, syncedLrc = false)?.let { return it }
        return null
    }

    private fun toLyrics(text: String, syncedLrc: Boolean): Lyrics? {
        val clean = text.replace("\u0000", "").trim().trimStart('\uFEFF')
        if (clean.isBlank()) return null
        val lyrics = LrcParser.parse(clean, "tags")
        return if (lyrics.isEmpty) null else lyrics
    }

    // -- utilitários de bytes -------------------------------------------------

    private fun u32be(data: ByteArray, pos: Int): Int {
        if (pos + 4 > data.size) return -1
        return ((data[pos].toInt() and 0xFF) shl 24) or
            ((data[pos + 1].toInt() and 0xFF) shl 16) or
            ((data[pos + 2].toInt() and 0xFF) shl 8) or
            (data[pos + 3].toInt() and 0xFF)
    }

    private fun u32le(data: ByteArray, pos: Int): Int {
        if (pos + 4 > data.size) return -1
        return (data[pos].toInt() and 0xFF) or
            ((data[pos + 1].toInt() and 0xFF) shl 8) or
            ((data[pos + 2].toInt() and 0xFF) shl 16) or
            ((data[pos + 3].toInt() and 0xFF) shl 24)
    }

    private fun syncSafe(data: ByteArray, pos: Int): Int {
        if (pos + 4 > data.size) return -1
        return ((data[pos].toInt() and 0x7F) shl 21) or
            ((data[pos + 1].toInt() and 0x7F) shl 14) or
            ((data[pos + 2].toInt() and 0x7F) shl 7) or
            (data[pos + 3].toInt() and 0x7F)
    }

    private fun ascii(data: ByteArray, pos: Int, len: Int): String {
        if (pos < 0 || pos + len > data.size) return ""
        return String(data, pos, len, StandardCharsets.ISO_8859_1)
    }

    private fun decode(data: ByteArray, start: Int, end: Int, encoding: Int): String {
        if (end <= start) return ""
        val bytes = data.copyOfRange(start, end.coerceAtMost(data.size))
        val text = when (encoding) {
            0 -> String(bytes, Charset.forName("windows-1252"))
            1 -> String(bytes, StandardCharsets.UTF_16)
            2 -> String(bytes, StandardCharsets.UTF_16BE)
            3 -> String(bytes, StandardCharsets.UTF_8)
            else -> LrcParser.decodeBytes(bytes)
        }
        return text.trimEnd('\u0000')
    }

    /** Lê texto terminado em zero (1 byte para Latin1/UTF-8; 2 bytes alinhados para UTF-16). */
    private fun readTerminated(data: ByteArray, start: Int, end: Int, encoding: Int): Pair<String, Int> {
        val wide = encoding == 1 || encoding == 2
        var pos = start
        var terminator = -1
        while (pos < end) {
            if (wide) {
                if (pos + 1 < end && data[pos].toInt() == 0 && data[pos + 1].toInt() == 0) {
                    terminator = pos
                    pos += 2
                    break
                }
                pos += 2
            } else {
                if (data[pos].toInt() == 0) {
                    terminator = pos
                    pos += 1
                    break
                }
                pos += 1
            }
        }
        if (terminator < 0) terminator = end
        var textStart = start
        // Remove BOM do começo do texto, se houver.
        if (wide && textStart + 1 < terminator) {
            val b0 = data[textStart].toInt() and 0xFF
            val b1 = data[textStart + 1].toInt() and 0xFF
            if ((b0 == 0xFE && b1 == 0xFF) || (b0 == 0xFF && b1 == 0xFE)) textStart += 2
        }
        val text = decode(data, textStart, terminator, encoding)
        return text to pos
    }

    private fun lrcTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val minutes = safe / 60_000L
        val seconds = (safe % 60_000L) / 1000L
        val centis = ((safe % 1000L) / 10L)
        return "[%02d:%02d.%02d]".format(minutes, seconds, centis)
    }

    // -- MP3 / ID3v2 ----------------------------------------------------------

    private fun parseId3(data: ByteArray): String? {
        if (data.size < 10) return null
        if (ascii(data, 0, 3) != "ID3") return null
        val version = data[3].toInt() and 0xFF
        val flags = data[5].toInt() and 0xFF
        val tagSize = syncSafe(data, 6)
        if (tagSize <= 0) return null
        var pos = 10
        val end = (10 + tagSize).coerceAtMost(data.size)
        if (flags and 0x40 != 0 && pos + 4 <= end) {
            // Cabeçalho estendido: v2.4 usa tamanho syncsafe (inclui os 4 bytes); v2.3 não inclui.
            val extSize = if (version >= 4) syncSafe(data, pos) else u32be(data, pos)
            pos += if (version >= 4) extSize.coerceAtLeast(4) else 4 + extSize.coerceAtLeast(0)
        }
        if (pos < 0 || pos >= end) return null
        var uslt: String? = null
        var sylt: String? = null
        var iterations = 0
        while (pos + 10 <= end && iterations++ < 512) {
            val id = ascii(data, pos, 4)
            if (id.isBlank() || id[0] == '\u0000') break
            val frameSize = if (version >= 4) syncSafe(data, pos + 4) else u32be(data, pos + 4)
            if (frameSize <= 0 || frameSize > end - (pos + 10)) break
            val payload = pos + 10
            val frameEnd = payload + frameSize
            when (id) {
                "USLT" -> if (uslt == null) uslt = parseUslt(data, payload, frameEnd)
                "SYLT" -> if (sylt == null) sylt = parseSylt(data, payload, frameEnd)
            }
            pos = frameEnd
        }
        return sylt?.takeIf { it.isNotBlank() } ?: uslt?.takeIf { it.isNotBlank() }
    }

    private fun parseUslt(data: ByteArray, start: Int, end: Int): String? {
        if (start + 4 > end) return null
        val encoding = data[start].toInt() and 0xFF
        val (_, afterDescriptor) = readTerminated(data, start + 4, end, encoding)
        if (afterDescriptor > end) return null
        val text = decode(data, afterDescriptor, end, encoding).trim()
        return text.ifBlank { null }
    }

    private fun parseSylt(data: ByteArray, start: Int, end: Int): String? {
        if (start + 6 > end) return null
        val encoding = data[start].toInt() and 0xFF
        val timestampFormat = data[start + 4].toInt() and 0xFF
        // 1 = frames MPEG (não usado aqui), 2 = milissegundos.
        if (timestampFormat != 2) return null
        var pos = start + 5
        val (_, afterDescriptor) = readTerminated(data, pos, end, encoding)
        pos = afterDescriptor
        val builder = StringBuilder()
        var guard = 0
        while (pos + 4 <= end && guard++ < 2048) {
            val (text, afterText) = readTerminated(data, pos, end, encoding)
            pos = afterText
            if (pos + 4 > end) break
            val timestamp = u32be(data, pos).toLong() and 0xFFFFFFFFL
            pos += 4
            if (text.isNotBlank()) builder.append(lrcTimestamp(timestamp)).append(text.trim()).append('\n')
        }
        val out = builder.toString().trim()
        return out.ifBlank { null }
    }

    // -- FLAC / Vorbis comments ----------------------------------------------

    private fun parseFlac(data: ByteArray): String? {
        if (data.size < 8 || ascii(data, 0, 4) != "fLaC") return null
        var pos = 4
        var blocks = 0
        while (pos + 4 <= data.size && blocks++ < 32) {
            val header = data[pos].toInt() and 0xFF
            val last = header and 0x80 != 0
            val type = header and 0x7F
            val length = ((data[pos + 1].toInt() and 0xFF) shl 16) or
                ((data[pos + 2].toInt() and 0xFF) shl 8) or
                (data[pos + 3].toInt() and 0xFF)
            val payload = pos + 4
            val end = (payload + length).coerceAtMost(data.size)
            if (type == 4) {
                parseVorbisComment(data, payload, end)?.let { if (it.isNotBlank()) return it }
            }
            if (last) break
            pos = payload + length
        }
        return null
    }

    private fun parseVorbisComment(data: ByteArray, start: Int, end: Int): String? {
        if (start + 8 > end) return null
        val vendorLen = u32le(data, start)
        if (vendorLen < 0) return null
        var pos = start + 4 + vendorLen
        if (pos + 4 > end) return null
        val count = u32le(data, pos)
        if (count < 0 || count > 512) return null
        pos += 4
        var lyrics: String? = null
        for (i in 0 until count) {
            if (pos + 4 > end) break
            val len = u32le(data, pos)
            pos += 4
            if (len < 0 || pos + len > end) break
            val comment = String(data, pos, len, StandardCharsets.UTF_8)
            pos += len
            val eq = comment.indexOf('=')
            if (eq <= 0) continue
            val key = comment.substring(0, eq).trim().uppercase()
            val value = comment.substring(eq + 1)
            if (key == "LYRICS" || key == "UNSYNCEDLYRICS" || key == "SYNCEDLYRICS") {
                if (value.isNotBlank()) {
                    lyrics = value
                    break
                }
            }
        }
        return lyrics
    }

    // -- MP4 / M4A (©lyr) ----------------------------------------------------

    private fun parseMp4(data: ByteArray): String? {
        // Procura o átomo ©lyr (0xA9 'l' 'y' 'r') e o filho "data" logo em seguida.
        val markers = listOf(byteArrayOf(0xA9.toByte(), 'l'.code.toByte(), 'y'.code.toByte(), 'r'.code.toByte()))
        for (marker in markers) {
            var searchFrom = 0
            while (searchFrom + 4 < data.size) {
                val at = indexOf(data, marker, searchFrom)
                if (at < 0) break
                val after = at + 4
                val dataPos = indexOf(data, "data".toByteArray(StandardCharsets.ISO_8859_1), after, minOf(data.size, after + 96))
                if (dataPos >= 4) {
                    val atomSize = u32be(data, dataPos - 4)
                    val payloadStart = dataPos + 12
                    val payloadEnd = if (atomSize > 16) minOf(data.size, (dataPos - 4) + atomSize) else data.size
                    if (payloadStart < payloadEnd) {
                        val text = String(data, payloadStart, payloadEnd - payloadStart, StandardCharsets.UTF_8)
                        if (text.isNotBlank()) return text
                    }
                }
                searchFrom = after
            }
        }
        return null
    }

    private fun indexOf(data: ByteArray, needle: ByteArray, from: Int, to: Int = data.size): Int {
        if (needle.isEmpty() || to - from < needle.size) return -1
        val last = to - needle.size
        var i = from.coerceAtLeast(0)
        while (i <= last) {
            var j = 0
            while (j < needle.size && data[i + j] == needle[j]) j++
            if (j == needle.size) return i
            i++
        }
        return -1
    }

    // -- Heurística para OGG/OPUS e arquivos desconhecidos -------------------

    private fun parseGeneric(data: ByteArray): String? {
        val view = String(data, StandardCharsets.ISO_8859_1)
        val regex = Regex("(?i)(?:UNSYNCED|SYNCED)?LYRICS=")
        val match = regex.find(view) ?: return null
        val start = match.range.last + 1
        var end = start
        while (end < data.size) {
            val b = data[end].toInt() and 0xFF
            val printable = b in 0x20..0x7E || b == 0x09 || b == 0x0A || b == 0x0D || b in 0xC2..0xF4
            if (!printable) break
            end++
        }
        if (end <= start) return null
        val raw = data.copyOfRange(start, end)
        val text = String(raw, StandardCharsets.UTF_8).trim()
        return text.ifBlank { null }
    }
}
