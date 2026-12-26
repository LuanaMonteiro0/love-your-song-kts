package com.loveyoursong.app.core

import java.nio.charset.StandardCharsets
import kotlin.math.pow

/**
 * Leitura heurística de etiquetas ReplayGain embutidas (MP3/ID3v2, FLAC/Vorbis, MP4/M4A, OGG).
 * Os nomes das tags e os valores em dB são ASCII/UTF-8, então basta procurar no começo/fim do arquivo.
 */
object ReplayGainTag {

    private val TRACK_RE = Regex("(?i)replaygain_track_gain[^0-9+\\-]{0,24}([+-]?\\d+(?:[.,]\\d+)?)\\s*db")
    private val ALBUM_RE = Regex("(?i)replaygain_album_gain[^0-9+\\-]{0,24}([+-]?\\d+(?:[.,]\\d+)?)\\s*db")

    /** Extrai o ganho em dB (track tem prioridade sobre album), ou null se não houver etiqueta. */
    fun parse(data: ByteArray): Float? {
        if (data.isEmpty()) return null
        trackGain(data)?.let { return it }
        return albumGain(data)
    }

    fun trackGain(data: ByteArray): Float? = find(data, TRACK_RE)

    fun albumGain(data: ByteArray): Float? = find(data, ALBUM_RE)

    private fun find(data: ByteArray, regex: Regex): Float? {
        val views = listOf(
            String(data, StandardCharsets.ISO_8859_1),
            String(data, StandardCharsets.UTF_16LE),
        )
        for (text in views) {
            val match = regex.find(text) ?: continue
            val raw = match.groupValues[1].replace(',', '.')
            val value = raw.toFloatOrNull() ?: continue
            if (value in -40f..40f) return value
        }
        return null
    }
}

/**
 * Fator de atenuação linear para um ganho ReplayGain em dB.
 * Ganhos positivos são limitados a 1.0 para não estourar a saída.
 */
fun replayGainFactor(gainDb: Float?): Float {
    if (gainDb == null || gainDb >= 0f) return 1f
    return 10f.pow(gainDb / 20f).coerceIn(0.05f, 1f)
}
