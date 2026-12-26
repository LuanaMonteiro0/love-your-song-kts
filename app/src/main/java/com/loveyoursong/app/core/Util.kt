package com.loveyoursong.app.core

import java.text.Normalizer
import java.util.Locale
import kotlin.math.max

/** Pequenos utilitários de texto e tempo compartilhados pelo núcleo e pela interface. */

fun formatTime(ms: Long, showHours: Boolean = false): String {
    val totalSeconds = max(0L, ms) / 1000
    val hours = totalSeconds / 3600
    val rest = totalSeconds % 3600
    val minutes = rest / 60
    val seconds = rest % 60
    return if (showHours && hours > 0) {
        "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds)
    } else {
        "%d:%02d".format(Locale.ROOT, minutes, seconds)
    }
}

fun formatTotalTime(ms: Long): String {
    val minutes = max(0L, ms) / 60000
    if (minutes >= 60) {
        val hours = minutes / 60
        val mins = minutes % 60
        return if (mins > 0) "$hours h ${"%02d".format(Locale.ROOT, mins)} min" else "$hours h"
    }
    if (minutes >= 1) return "$minutes min"
    return "${max(0L, ms) / 1000} s"
}

private val WHITESPACE_RE = Regex("\\s+")
private val NATURAL_PART_RE = Regex("\\d+|\\D+")

/** Minúsculas e sem acentos, para busca e ordenação amigáveis em português. */
fun normalizeText(text: String?): String {
    if (text.isNullOrEmpty()) return ""
    val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
    val stripped = buildString(decomposed.length) {
        for (ch in decomposed) {
            when (Character.getType(ch).toByte()) {
                Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> Unit
                else -> append(ch)
            }
        }
    }
    return stripped.lowercase(Locale.ROOT).trim().split(WHITESPACE_RE).filter { it.isNotEmpty() }.joinToString(" ")
}

/** Parte de uma chave de ordenação natural: números valem menos que textos. */
data class NaturalPart(val number: Int?, val text: String) : Comparable<NaturalPart> {
    override fun compareTo(other: NaturalPart): Int {
        if (number != null && other.number != null) return number.compareTo(other.number)
        if (number != null) return -1
        if (other.number != null) return 1
        return text.compareTo(other.text)
    }
}

/** Chave de ordenação que coloca "Faixa 2" antes de "Faixa 10". */
fun naturalKey(text: String?): List<NaturalPart> {
    val normalized = normalizeText(text)
    if (normalized.isEmpty()) return emptyList()
    val result = ArrayList<NaturalPart>()
    for (match in NATURAL_PART_RE.findAll(normalized)) {
        val part = match.value
        if (part.isEmpty()) continue
        if (part.all { it.isDigit() }) {
            val number = part.toIntOrNull() ?: Int.MAX_VALUE
            result.add(NaturalPart(number, ""))
        } else {
            result.add(NaturalPart(null, part))
        }
    }
    return result
}

fun compareNaturalKeys(ka: List<NaturalPart>, kb: List<NaturalPart>): Int {
    val n = minOf(ka.size, kb.size)
    for (i in 0 until n) {
        val c = ka[i].compareTo(kb[i])
        if (c != 0) return c
    }
    return ka.size.compareTo(kb.size)
}

fun compareNatural(a: String?, b: String?): Int {
    if (a == b) return 0
    return compareNaturalKeys(naturalKey(a), naturalKey(b))
}

val NATURAL_ORDER: Comparator<String?> = Comparator { a, b -> compareNatural(a, b) }

fun isUnknownArtist(artist: String?): Boolean =
    normalizeText(artist) in setOf("", "artista desconhecido", "unknown artist")

private val LEADING_TRACK_RE = Regex("^\\s*(\\d{1,3})[\\s.\\-_)]+")
private val INVALID_NAME_RE = Regex("[\\\\/:*?\"<>|]+")

/** Separa "Artista - Título" do nome do arquivo; devolve (título, artista). */
fun splitArtistTitle(stem: String): Pair<String, String> {
    val base = LEADING_TRACK_RE.replace(stem.replace(Regex("^\\s+"), ""), "").trim()
    if (" - " in base) {
        val idx = base.indexOf(" - ")
        val left = base.substring(0, idx).trim()
        val right = base.substring(idx + 3).trim()
        if (left.isNotEmpty() && right.isNotEmpty()) return right to left
    }
    return (base.ifBlank { stem }) to ""
}

fun safeFileStem(text: String): String {
    val cleaned = INVALID_NAME_RE.replace(text, " ").trim().trimEnd('.')
    return cleaned.ifEmpty { "musica" }
}

fun shorten(text: String, limit: Int = 48): String {
    val trimmed = text.trim()
    if (trimmed.length <= limit) return trimmed
    return trimmed.take(max(1, limit - 1)).trimEnd() + "…"
}

/** "44.1 kHz" a partir de 44100 (sem zeros à direita, como o `%g` do Python). */
fun formatSampleRate(sampleRate: Int): String {
    if (sampleRate <= 0) return ""
    val khz = sampleRate / 1000.0
    val rounded = Math.round(khz * 1000.0) / 1000.0
    val text = if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
    return "$text kHz"
}
