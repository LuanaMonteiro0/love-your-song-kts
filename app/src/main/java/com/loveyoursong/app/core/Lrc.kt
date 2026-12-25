package com.loveyoursong.app.core

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Leitura e interpretação de arquivos `.lrc` (simples, sincronizados e aprimorados).
 *
 * * `[mm:ss.xx]`, `[mm:ss.xxx]`, `[mm:ss]` e `[mm:ss:xx]` viram tempos em ms.
 * * Vários tempos na mesma linha geram um verso por tempo.
 * * `[offset:N]` positivo antecipa a letra em N ms (tempo efetivo = tempo − offset).
 * * Letras com marcação de palavra (`<mm:ss.xx>`) guardam os tempos de cada pedaço.
 * * Linhas sem tempo nenhum formam uma letra sem sincronia (`synced = false`).
 */

data class Word(val text: String, val startMs: Int? = null)

data class LyricLine(
    val startMs: Int?,
    val text: String,
    val words: List<Word> = emptyList(),
) {
    val synced: Boolean get() = startMs != null
    val hasWordTiming: Boolean get() = words.size > 1 && words.all { it.startMs != null }
}

class Lyrics(
    val lines: List<LyricLine>,
    val metadata: Map<String, String> = emptyMap(),
    val synced: Boolean = false,
    val source: String = "",
) {
    private val timedIndices: IntArray
    private val timedStarts: IntArray

    init {
        val timed = lines.withIndex()
            .filter { it.value.startMs != null }
            .sortedBy { it.value.startMs } // stable, como o sort do Python
        timedIndices = IntArray(timed.size) { timed[it].index }
        timedStarts = IntArray(timed.size) { timed[it].value.startMs ?: 0 }
    }

    fun meta(key: String, default: String = ""): String = metadata[key.lowercase()] ?: default

    val title: String get() = meta("ti")
    val artist: String get() = meta("ar")
    val album: String get() = meta("al")

    val offsetMs: Int
        get() = meta("offset").trim().replace(',', '.').toDoubleOrNull()?.toInt() ?: 0

    val timedCount: Int get() = timedIndices.size
    val isEmpty: Boolean get() = lines.isEmpty()

    /** Índice do verso que está tocando em `positionMs`; -1 antes do primeiro. */
    fun activeIndex(positionMs: Long): Int {
        if (timedStarts.isEmpty()) return -1
        val value = positionMs.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
        // bisect_right: primeiro índice com timedStarts[i] > value, menos 1.
        var lo = 0
        var hi = timedStarts.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (timedStarts[mid] <= value) lo = mid + 1 else hi = mid
        }
        val slot = lo - 1
        if (slot < 0) return -1
        return timedIndices[slot]
    }

    fun lineStartMs(index: Int): Int? {
        if (index in lines.indices) return lines[index].startMs
        return null
    }

    /** Quando o verso termina: início do próximo verso com tempo, ou a duração. */
    fun lineEndMs(index: Int, fallbackDurationMs: Long? = null): Long? {
        if (index !in lines.indices) return null
        val start = lines[index].startMs ?: return null
        val slot = timedIndices.indexOf(index)
        if (slot >= 0 && slot + 1 < timedIndices.size) return timedStarts[slot + 1].toLong()
        if (fallbackDurationMs != null && fallbackDurationMs > start) return fallbackDurationMs
        return null
    }
}

private val TIME_TAG_RE = Regex("^\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]")
private val META_TAG_RE = Regex("^\\[([A-Za-z][A-Za-z0-9#_+-]*):(.*)\\]\\s*$")
private val INLINE_TIME_RE = Regex("<(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?>")

private fun fractionToMs(fraction: String?): Int {
    if (fraction.isNullOrEmpty()) return 0
    val digits = fraction.take(3)
    return when (digits.length) {
        1 -> digits.toInt() * 100
        2 -> digits.toInt() * 10
        else -> digits.toInt()
    }
}

private data class RawEntry(val order: Int, val timestamps: List<Int>, val text: String)

object LrcParser {

    /** Decodifica o arquivo aceitando UTF-8 (com ou sem BOM), UTF-16 e Windows-1252. */
    fun decodeBytes(data: ByteArray): String {
        if (data.isEmpty()) return ""
        if (data.size >= 3 && data[0] == 0xEF.toByte() && data[1] == 0xBB.toByte() && data[2] == 0xBF.toByte()) {
            return String(data, 3, data.size - 3, StandardCharsets.UTF_8)
        }
        if (data.size >= 2 && ((data[0] == 0xFF.toByte() && data[1] == 0xFE.toByte()) || (data[0] == 0xFE.toByte() && data[1] == 0xFF.toByte()))) {
            try {
                return String(data, StandardCharsets.UTF_16)
            } catch (_: Exception) {
                // cai no UTF-8/Windows-1252
            }
        }
        return try {
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(data)).toString()
        } catch (_: CharacterCodingException) {
            String(data, Charset.forName("windows-1252"))
        }
    }

    private fun parseInlineWords(text: String, lineStartMs: Int?, offsetMs: Int): Pair<String, List<Word>> {
        if ('<' !in text) return text to emptyList()
        val matches = INLINE_TIME_RE.findAll(text).toList()
        if (matches.isEmpty()) return text to emptyList()

        val words = ArrayList<Word>()
        val prefix = text.substring(0, matches.first().range.first)
        if (prefix.isNotBlank()) words.add(Word(prefix, lineStartMs))

        for ((position, match) in matches.withIndex()) {
            val end = if (position + 1 < matches.size) matches[position + 1].range.first else text.length
            val chunk = text.substring(match.range.last + 1, end)
            if (chunk.isEmpty()) continue
            val minutes = match.groupValues[1].toInt()
            val seconds = match.groupValues[2].toInt()
            val rawMs = (minutes * 60 + seconds) * 1000 + fractionToMs(match.groupValues[3])
            val startMs = maxOf(0, rawMs - offsetMs)
            if (chunk.isBlank() && words.isNotEmpty()) {
                // Espaço entre dois pedaços pertence ao pedaço anterior.
                val last = words.removeAt(words.size - 1)
                words.add(Word(last.text + chunk, last.startMs))
            } else {
                words.add(Word(chunk, startMs))
            }
        }

        if (words.isNotEmpty() && words[0].startMs == null) {
            words[0] = Word(words[0].text, lineStartMs)
        }

        val cleanText = words.joinToString("") { it.text }.replace(Regex("[ \\t]{2,}"), " ").trim()
        if (words.count { it.text.isNotBlank() } > 1) return cleanText to words
        return cleanText to emptyList()
    }

    /** Interpreta o conteúdo de um `.lrc` e devolve `Lyrics`. */
    fun parse(text: String, source: String = ""): Lyrics {
        val metadata = LinkedHashMap<String, String>()
        val entries = ArrayList<RawEntry>()
        var order = 0

        for (rawLine in text.split("\r\n", "\n", "\r")) {
            val line = rawLine.replace("\u0000", "").trimStart('\uFEFF').trim()
            if (line.isEmpty()) continue

            val timestamps = ArrayList<Int>()
            var rest = line
            while (rest.startsWith("[")) {
                val m = TIME_TAG_RE.find(rest) ?: break
                val minutes = m.groupValues[1].toInt()
                val seconds = m.groupValues[2].toInt()
                val millis = (minutes * 60 + seconds) * 1000 + fractionToMs(m.groupValues[3])
                timestamps.add(millis)
                rest = rest.substring(m.range.last + 1).trimStart()
            }

            if (timestamps.isNotEmpty()) {
                entries.add(RawEntry(order++, timestamps, rest.trim()))
                continue
            }

            val meta = META_TAG_RE.matchEntire(line)
            if (meta != null) {
                metadata[meta.groupValues[1].lowercase()] = meta.groupValues[2].trim()
                continue
            }

            entries.add(RawEntry(order++, emptyList(), line))
        }

        val offsetMs = metadata["offset"]?.trim()?.replace(',', '.')?.toDoubleOrNull()?.toInt() ?: 0

        val lines = ArrayList<LyricLine>()
        val hasTimed = entries.any { it.timestamps.isNotEmpty() }

        for (entry in entries) {
            if (entry.timestamps.isEmpty()) {
                if (entry.text.isNotEmpty()) lines.add(LyricLine(null, entry.text))
                continue
            }
            val singleTimestamp = entry.timestamps.size == 1
            for (rawStart in entry.timestamps) {
                val effectiveStart = maxOf(0, rawStart - offsetMs)
                var (cleanText, words) = parseInlineWords(entry.text, effectiveStart, offsetMs)
                if (cleanText.isEmpty()) continue
                if (!singleTimestamp) words = emptyList()
                lines.add(LyricLine(effectiveStart, cleanText, words))
            }
        }

        val finalLines = if (hasTimed) {
            val timed = lines.filter { it.startMs != null }.sortedBy { it.startMs }
            val untimed = lines.filter { it.startMs == null }
            timed + untimed
        } else {
            lines
        }
        return Lyrics(lines = finalLines, metadata = metadata, synced = hasTimed, source = source)
    }

    fun load(data: ByteArray, source: String = ""): Lyrics = parse(decodeBytes(data), source)

    /** "synced" (com marcações de tempo), "plain" (só texto) ou "none". */
    fun kind(lyrics: Lyrics?): String {
        if (lyrics == null || lyrics.isEmpty) return "none"
        return if (lyrics.synced && lyrics.timedCount > 0) "synced" else "plain"
    }
}
