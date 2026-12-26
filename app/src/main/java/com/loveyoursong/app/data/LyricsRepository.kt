package com.loveyoursong.app.data

import android.content.Context
import android.net.Uri
import com.loveyoursong.app.core.EmbeddedLyrics
import com.loveyoursong.app.core.LrcParser
import com.loveyoursong.app.core.Lyrics
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile

/** Carrega arquivos `.lrc` (URI de documento, URI de conteúdo ou caminho comum) e diz o tipo da letra. */
class LyricsRepository(private val context: Context) {

    fun readBytes(uri: String): ByteArray? {
        return try {
            when {
                uri.startsWith("content://", ignoreCase = true) ->
                    context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
                uri.startsWith("file://", ignoreCase = true) -> File(Uri.parse(uri).path ?: return null).takeIf { it.isFile }?.readBytes()
                else -> File(uri).takeIf { it.isFile }?.readBytes()
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Lê e interpreta o `.lrc`; devolve null se não foi possível ler. */
    fun load(uri: String, source: String = uri): Lyrics? {
        val bytes = readBytes(uri) ?: return null
        return try {
            LrcParser.load(bytes, source)
        } catch (_: Exception) {
            null
        }
    }

    /** "synced" (com tempos), "plain" (só texto) ou "none" (vazio/ilegível). */
    fun kindOf(uri: String): String {
        val lyrics = load(uri) ?: return "none"
        if (lyrics.isEmpty) return "none"
        return LrcParser.kind(lyrics)
    }

    fun exists(uri: String): Boolean = readBytes(uri) != null

    /**
     * Tenta ler uma letra embutida nas etiquetas do próprio áudio (USLT/SYLT, Vorbis LYRICS,
     * MP4 ©lyr). Lê só o começo e o fim do arquivo, o suficiente para as etiquetas.
     */
    fun loadEmbedded(uri: String): Lyrics? {
        val bytes = readForTags(uri) ?: return null
        return try {
            EmbeddedLyrics.parse(bytes)
        } catch (_: Exception) {
            null
        }
    }

    private fun readForTags(uri: String): ByteArray? {
        val cap = 1_500_000
        return try {
            when {
                uri.startsWith("content://", ignoreCase = true) -> {
                    context.contentResolver.openInputStream(Uri.parse(uri))?.use { stream ->
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(64 * 1024)
                        var total = 0
                        while (total < cap * 2) {
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            total += read
                        }
                        out.toByteArray()
                    }
                }
                uri.startsWith("file://", ignoreCase = true) || !uri.contains("://") -> {
                    val path = if (uri.startsWith("file://", ignoreCase = true)) Uri.parse(uri).path else uri
                    val file = path?.let { File(it) } ?: return null
                    if (!file.isFile) return null
                    RandomAccessFile(file, "r").use { raf ->
                        val length = raf.length()
                        if (length <= cap * 2L) {
                            val bytes = ByteArray(length.toInt().coerceAtLeast(0))
                            raf.readFully(bytes)
                            bytes
                        } else {
                            val head = ByteArray(cap)
                            raf.readFully(head)
                            val tail = ByteArray(cap)
                            raf.seek(length - cap)
                            raf.readFully(tail)
                            head + tail
                        }
                    }
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }
}
