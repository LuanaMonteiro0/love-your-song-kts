package com.loveyoursong.app.data

import android.content.Context
import android.net.Uri
import com.loveyoursong.app.core.LrcParser
import com.loveyoursong.app.core.Lyrics
import java.io.File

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
}
