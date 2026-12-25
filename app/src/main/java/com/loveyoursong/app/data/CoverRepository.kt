package com.loveyoursong.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import com.loveyoursong.app.core.Track
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Capas: embutida no áudio → imagem da pasta (`cover.jpg`, `folder.png`…) → arte gerada.
 * Mantém caches LRU de bitmaps e um fundo ambiente suave derivado da capa.
 */
class CoverRepository(private val context: Context) {

    private val metadataReader = MetadataReader(context)

    @Volatile
    var folderCovers: Map<String, String> = emptyMap()

    private val coverCache = object : LruCache<String, Bitmap>(64) {}

    private val embeddedCache = ConcurrentHashMap<String, ByteArray>()

    private val backdropCache = object : LruCache<String, Bitmap>(4) {}

    /** Capa quadrada de `sizePx` para a faixa; nunca falha (cai na arte gerada). */
    fun cover(track: Track, sizePx: Int): Bitmap {
        val size = sizePx.coerceIn(24, 2048)
        val folderCoverUri = folderCovers[track.folder].orEmpty()
        val key = "${track.path}|${track.mtime}|${track.size}|$folderCoverUri|$size"
        coverCache.get(key)?.let { return it }

        val bitmap = try {
            val embedded = embeddedArt(track)
            val art = if (embedded != null) decodeSquare(embedded, size) else null
            val folder = if (art == null && folderCoverUri.isNotEmpty()) decodeUriSquare(folderCoverUri, size) else null
            art ?: folder ?: GeneratedCover.render(track, size)
        } catch (_: Throwable) {
            try {
                GeneratedCover.render(track, size)
            } catch (_: Throwable) {
                Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            }
        }
        coverCache.put(key, bitmap)
        return bitmap
    }

    /** Devolve a capa já em cache (sem carregar nada), para evitar piscar ao rolar listas. */
    fun peek(track: Track, sizePx: Int): Bitmap? {
        val size = sizePx.coerceIn(24, 2048)
        val folderCoverUri = folderCovers[track.folder].orEmpty()
        return coverCache.get("${track.path}|${track.mtime}|${track.size}|$folderCoverUri|$size")
    }

    /** Fundo ambiente: capa bem reduzida e ampliada de novo, para ficar suave. */
    fun backdrop(track: Track): Bitmap {
        val key = "${track.path}|${track.mtime}|${track.size}|${folderCovers[track.folder].orEmpty()}"
        backdropCache.get(key)?.let { return it }
        val source = cover(track, 64)
        val tiny = Bitmap.createScaledBitmap(source, 8, 8, true)
        val out = Bitmap.createScaledBitmap(tiny, 96, 96, true)
        backdropCache.put(key, out)
        return out
    }

    fun clearCaches() {
        coverCache.evictAll()
        backdropCache.evictAll()
        embeddedCache.clear()
    }

    private fun embeddedArt(track: Track): ByteArray? {
        val key = track.path
        embeddedCache[key]?.let { return it }
        val bytes = try {
            metadataReader.readEmbeddedArt(track.path)
        } catch (_: Exception) {
            null
        }
        if (bytes != null && bytes.isNotEmpty()) {
            embeddedCache[key] = bytes
            return bytes
        }
        return null
    }

    private fun decodeUriSquare(uri: String, sizePx: Int): Bitmap? {
        val bytes = try {
            when {
                uri.startsWith("content://", ignoreCase = true) ->
                    context.contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
                uri.startsWith("file://", ignoreCase = true) -> File(Uri.parse(uri).path ?: return null).takeIf { it.isFile }?.readBytes()
                else -> File(uri).takeIf { it.isFile }?.readBytes()
            }
        } catch (_: Exception) {
            null
        } ?: return null
        return decodeSquare(bytes, sizePx)
    }

    private fun decodeSquare(bytes: ByteArray, sizePx: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            var halfW = bounds.outWidth / 2
            var halfH = bounds.outHeight / 2
            while (halfW / sample >= sizePx && halfH / sample >= sizePx) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
            val side = minOf(decoded.width, decoded.height)
            if (side <= 0) return null
            val x = (decoded.width - side) / 2
            val y = (decoded.height - side) / 2
            val square = if (decoded.width == side && decoded.height == side) decoded
            else Bitmap.createBitmap(decoded, x, y, side, side)
            if (square.width == sizePx) square else Bitmap.createScaledBitmap(square, sizePx, sizePx, true)
        } catch (_: Throwable) {
            null
        }
    }
}
