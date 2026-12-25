package com.loveyoursong.app.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.loveyoursong.app.core.PathTools
import com.loveyoursong.app.core.Track
import com.loveyoursong.app.core.isSupportedAudio
import com.loveyoursong.app.core.splitArtistTitle
import java.io.File

/** Lê etiquetas, duração e capa embutida usando o MediaMetadataRetriever do Android. */
class MetadataReader(private val context: Context) {

    /** Lê uma faixa do arquivo/URI; nunca lança exceção por arquivo corrompido. */
    fun read(uri: String, displayName: String, size: Long, mtime: Long): Track {
        var title = ""
        var artist = ""
        var album = ""
        var durationMs = 0L
        var trackNo = 0
        var sampleRate = 0
        var bits = 0
        var bitrate = 0
        var mime = ""

        val mmr = MediaMetadataRetriever()
        try {
            setDataSource(mmr, uri)
            title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim().orEmpty()
            artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim().orEmpty()
                .ifEmpty { mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.trim().orEmpty() }
            album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim().orEmpty()
            durationMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            trackNo = parseTrackNumber(mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER).orEmpty())
            bitrate = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            mime = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                sampleRate = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull() ?: 0
                bits = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull() ?: 0
            }
        } catch (_: Exception) {
            // arquivo corrompido ou formato não reconhecido: segue com os padrões
        } finally {
            runCatching { mmr.release() }
        }

        val stem = stemOf(displayName)
        val (fallbackTitle, fallbackArtist) = splitArtistTitle(stem)
        if (title.isEmpty()) title = fallbackTitle
        if (artist.isEmpty()) artist = fallbackArtist

        return Track(
            path = uri,
            title = title.ifBlank { stem },
            artist = artist.trim(),
            album = album.trim(),
            durationMs = durationMs,
            trackNo = trackNo,
            format = formatFromMimeAndName(mime, displayName),
            sampleRate = sampleRate,
            bitsPerSample = bits,
            bitrate = bitrate,
            size = size,
            mtime = mtime,
        )
    }

    /** Extrai a capa embutida no áudio (JPEG/PNG etc.), se houver. */
    fun readEmbeddedArt(uri: String): ByteArray? {
        val mmr = MediaMetadataRetriever()
        return try {
            setDataSource(mmr, uri)
            mmr.embeddedPicture
        } catch (_: Exception) {
            null
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun setDataSource(mmr: MediaMetadataRetriever, uri: String) {
        when {
            uri.startsWith("content://", ignoreCase = true) -> mmr.setDataSource(context, Uri.parse(uri))
            uri.startsWith("file://", ignoreCase = true) -> mmr.setDataSource(Uri.parse(uri).path)
            else -> mmr.setDataSource(uri)
        }
    }

    companion object {
        /** "3/12" → 3; "03" → 3; vazio → 0. */
        fun parseTrackNumber(raw: String): Int {
            val digits = StringBuilder()
            for (ch in raw.trim()) {
                if (ch.isDigit()) digits.append(ch) else break
            }
            return digits.toString().toIntOrNull() ?: 0
        }

        private fun stemOf(displayName: String): String {
            val name = displayName.substringAfterLast('/').substringAfterLast('\\')
            val dot = name.lastIndexOf('.')
            return if (dot > 0) name.substring(0, dot) else name
        }

        fun formatFromMimeAndName(mime: String, displayName: String): String {
            val ext = fileNameOf(displayName).substringAfterLast('.', "").lowercase()
            val m = mime.lowercase()
            return when {
                "mpeg" in m && "mp4" !in m -> "MP3"
                "flac" in m -> "FLAC"
                "x-wav" in m || "wave" in m || "wav" in m -> "WAV"
                "opus" in m -> "OPUS"
                "ogg" in m || "vorbis" in m -> "OGG"
                "aac" in m && "mp4" !in m -> "AAC"
                "mp4" in m || "m4a" in m -> if (ext == "mp4" || "video" in m) "MP4" else "M4A"
                "x-ms-wma" in m || "wma" in m -> "WMA"
                ext.isNotEmpty() -> ext.uppercase()
                else -> "ÁUDIO"
            }
        }

        private fun fileNameOf(displayName: String): String =
            displayName.substringAfterLast('/').substringAfterLast('\\')

        /** Nome do arquivo a partir de uma URI ou caminho. */
        fun displayNameOf(uri: String, fallbackName: String? = null): String {
            if (!fallbackName.isNullOrBlank()) return fallbackName
            if (PathTools.isContentUri(uri)) return PathTools.fileName(uri)
            return File(uri).name.ifEmpty { PathTools.fileName(uri) }
        }

        fun isPlayable(uri: String, displayName: String): Boolean =
            isSupportedAudio(displayName) || uri.let { !PathTools.isContentUri(it) && isSupportedAudio(it) } || PathTools.isContentUri(uri)
    }
}
