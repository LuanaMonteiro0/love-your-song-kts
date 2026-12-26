package com.loveyoursong.app.data

import android.content.Context
import android.net.Uri
import com.loveyoursong.app.core.ReplayGainTag
import java.io.File
import java.io.RandomAccessFile

/** Lê as etiquetas ReplayGain do início do arquivo (ID3/FLAC/MP4/OGG). */
object ReplayGainReader {

    private const val MAX_BYTES = 900_000

    fun read(context: Context, uri: String): Float? {
        val bytes = try {
            when {
                uri.startsWith("content://", ignoreCase = true) ->
                    context.contentResolver.openInputStream(Uri.parse(uri))?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(32 * 1024)
                        var total = 0
                        while (total < MAX_BYTES) {
                            val n = input.read(buffer)
                            if (n <= 0) break
                            val take = minOf(n, MAX_BYTES - total)
                            out.write(buffer, 0, take)
                            total += take
                        }
                        out.toByteArray()
                    }
                uri.startsWith("file://", ignoreCase = true) -> {
                    val path = Uri.parse(uri).path ?: return null
                    readLocalFile(File(path))
                }
                else -> readLocalFile(File(uri))
            }
        } catch (_: Exception) {
            null
        } ?: return null
        return ReplayGainTag.parse(bytes)
    }

    private fun readLocalFile(file: File): ByteArray? {
        if (!file.isFile) return null
        return RandomAccessFile(file, "r").use { raf ->
            val length = minOf(raf.length(), MAX_BYTES.toLong()).toInt()
            val bytes = ByteArray(length)
            raf.readFully(bytes)
            bytes
        }
    }
}
