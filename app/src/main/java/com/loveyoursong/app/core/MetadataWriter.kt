package com.loveyoursong.app.core

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

/** Campos editáveis das etiquetas de uma faixa. */
data class MetadataFields(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val trackNo: Int = 0,
)

class MetadataWriteException(message: String) : Exception(message)

/**
 * Gravação de etiquetas nos próprios arquivos de áudio, sem bibliotecas externas.
 * Suporta MP3 (ID3v2.2/2.3/2.4), FLAC (Vorbis comments) e M4A/MP4 (ilst).
 * As demais etiquetas existentes (capa, letra, replay gain etc.) são preservadas.
 */
object MetadataWriter {

    private val SUPPORTED_HINT = "Formatos suportados para edição: MP3, FLAC, M4A/MP4, OGG e OPUS."

    fun write(input: File, output: File, fields: MetadataFields, extensionHint: String = "") {
        val normalized = MetadataFields(
            title = fields.title.trim(),
            artist = fields.artist.trim(),
            album = fields.album.trim(),
            trackNo = fields.trackNo.coerceAtLeast(0),
        )
        val head = ByteArray(12)
        val read = input.inputStream().use { it.read(head) }.coerceAtLeast(0)
        val ext = extensionHint.trim().lowercase().trimStart('.')
        when {
            startsWith(head, read, "fLaC") -> writeFlac(input, output, normalized)
            startsWith(head, read, "ID3") -> writeMp3(input, output, normalized)
            startsWith(head, read, "OggS") -> writeOgg(input, output, normalized)
            read >= 8 && ascii(head, 4, 4) == "ftyp" -> writeMp4(input, output, normalized)
            ext == "mp3" || looksLikeMpegFrame(head, read) -> writeMp3(input, output, normalized)
            ext == "flac" -> writeFlac(input, output, normalized)
            ext in setOf("ogg", "oga", "opus") -> writeOgg(input, output, normalized)
            ext in setOf("m4a", "mp4", "m4b") -> writeMp4(input, output, normalized)
            else -> throw MetadataWriteException(
                "Não é possível editar os metadados deste formato de arquivo. $SUPPORTED_HINT",
            )
        }
    }

    // -- utilidades ----------------------------------------------------------

    private fun startsWith(bytes: ByteArray, length: Int, prefix: String): Boolean {
        val p = prefix.toByteArray(StandardCharsets.ISO_8859_1)
        if (length < p.size) return false
        for (i in p.indices) if (bytes[i] != p[i]) return false
        return true
    }

    private fun ascii(bytes: ByteArray, offset: Int, length: Int): String =
        String(bytes, offset, length, StandardCharsets.ISO_8859_1)

    private fun looksLikeMpegFrame(head: ByteArray, length: Int): Boolean {
        if (length < 2) return false
        val b0 = head[0].toInt() and 0xFF
        val b1 = head[1].toInt() and 0xFF
        return b0 == 0xFF && (b1 and 0xE0) == 0xE0
    }

    private fun be32(bytes: ByteArray, pos: Int): Int =
        ((bytes[pos].toInt() and 0xFF) shl 24) or
            ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
            ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
            (bytes[pos + 3].toInt() and 0xFF)

    private fun be32u(bytes: ByteArray, pos: Int): Long = be32(bytes, pos).toLong() and 0xFFFFFFFFL

    private fun be64u(bytes: ByteArray, pos: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (bytes[pos + i].toLong() and 0xFF)
        return v
    }

    private fun putBe32(bytes: ByteArray, pos: Int, value: Int) {
        bytes[pos] = ((value ushr 24) and 0xFF).toByte()
        bytes[pos + 1] = ((value ushr 16) and 0xFF).toByte()
        bytes[pos + 2] = ((value ushr 8) and 0xFF).toByte()
        bytes[pos + 3] = (value and 0xFF).toByte()
    }

    private fun putBe64(bytes: ByteArray, pos: Int, value: Long) {
        for (i in 0 until 8) bytes[pos + i] = ((value ushr ((7 - i) * 8)) and 0xFF).toByte()
    }

    private fun le32(bytes: ByteArray, pos: Int): Int =
        (bytes[pos].toInt() and 0xFF) or
            ((bytes[pos + 1].toInt() and 0xFF) shl 8) or
            ((bytes[pos + 2].toInt() and 0xFF) shl 16) or
            ((bytes[pos + 3].toInt() and 0xFF) shl 24)

    private fun le64(bytes: ByteArray, pos: Int): Long {
        var value = 0L
        for (i in 0 until 8) value = value or ((bytes[pos + i].toLong() and 0xFF) shl (i * 8))
        return value
    }

    private fun putLe32(bytes: ByteArray, pos: Int, value: Int) {
        bytes[pos] = (value and 0xFF).toByte()
        bytes[pos + 1] = ((value ushr 8) and 0xFF).toByte()
        bytes[pos + 2] = ((value ushr 16) and 0xFF).toByte()
        bytes[pos + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun putLe64(bytes: ByteArray, pos: Int, value: Long) {
        for (i in 0 until 8) bytes[pos + i] = ((value ushr (i * 8)) and 0xFF).toByte()
    }

    private fun startsWithBytes(data: ByteArray, prefix: ByteArray): Boolean {
        if (data.size < prefix.size) return false
        for (i in prefix.indices) if (data[i] != prefix[i]) return false
        return true
    }

    private fun syncSafe(bytes: ByteArray, pos: Int): Int =
        ((bytes[pos].toInt() and 0x7F) shl 21) or
            ((bytes[pos + 1].toInt() and 0x7F) shl 14) or
            ((bytes[pos + 2].toInt() and 0x7F) shl 7) or
            (bytes[pos + 3].toInt() and 0x7F)

    private fun syncSafeBytes(value: Int): ByteArray = byteArrayOf(
        ((value ushr 21) and 0x7F).toByte(),
        ((value ushr 14) and 0x7F).toByte(),
        ((value ushr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )

    private fun copyRange(input: RandomAccessFile, output: BufferedOutputStream, start: Long, count: Long) {
        if (count <= 0L) return
        input.seek(start)
        val buffer = ByteArray(64 * 1024)
        var remaining = count
        while (remaining > 0L) {
            val chunk = minOf(buffer.size.toLong(), remaining).toInt()
            val n = input.read(buffer, 0, chunk)
            if (n <= 0) break
            output.write(buffer, 0, n)
            remaining -= n
        }
    }

    // -- MP3 / ID3v2 ---------------------------------------------------------

    private fun writeMp3(input: File, output: File, fields: MetadataFields) {
        RandomAccessFile(input, "r").use { raf ->
            val fileLength = raf.length()
            val header = ByteArray(10)
            var hasTag = false
            var version = 3
            var flags = 0
            var tagSize = 0
            if (fileLength >= 10) {
                raf.readFully(header)
                hasTag = ascii(header, 0, 3) == "ID3"
                if (hasTag) {
                    version = header[3].toInt() and 0xFF
                    flags = header[5].toInt() and 0xFF
                    tagSize = syncSafe(header, 6)
                    if (version !in 2..4) throw MetadataWriteException("Etiqueta ID3 inválida.")
                    if ((flags and 0x80) != 0) {
                        throw MetadataWriteException("Esta etiqueta ID3 usa um formato antigo de sincronização e não pode ser editada com segurança.")
                    }
                    if (tagSize <= 0 || 10L + tagSize > fileLength) {
                        throw MetadataWriteException("Etiqueta ID3 inválida ou incompleta.")
                    }
                }
            }

            val preserved = ArrayList<ByteArray>()
            var totalTracks = 0
            var audioStart = 0L
            if (hasTag) {
                val body = ByteArray(tagSize)
                raf.seek(10L)
                raf.readFully(body)
                var pos = 0
                if ((flags and 0x40) != 0 && body.isNotEmpty()) {
                    pos = if (version == 4) {
                        syncSafe(body, 0).coerceAtLeast(4)
                    } else if (version == 3) {
                        (4 + be32(body, 0)).coerceAtLeast(4)
                    } else {
                        pos
                    }
                }
                while (pos < body.size) {
                    if (version == 2) {
                        if (pos + 6 > body.size) break
                        val id = ascii(body, pos, 3)
                        if (id.isBlank() || body[pos].toInt() == 0) break
                        val size = ((body[pos + 3].toInt() and 0xFF) shl 16) or
                            ((body[pos + 4].toInt() and 0xFF) shl 8) or
                            (body[pos + 5].toInt() and 0xFF)
                        if (size <= 0 || pos + 6 + size > body.size) break
                        val raw = body.copyOfRange(pos, pos + 6 + size)
                        if (id == "TRK") {
                            totalTracks = parseTotalTracks(decodeId3Text(body, pos + 6, size))
                        }
                        if (id !in setOf("TT2", "TP1", "TAL", "TRK")) preserved.add(raw)
                        pos += 6 + size
                    } else {
                        if (pos + 10 > body.size) break
                        val id = ascii(body, pos, 4)
                        if (id.isBlank() || body[pos].toInt() == 0) break
                        val size = if (version == 4) syncSafe(body, pos + 4) else be32(body, pos + 4)
                        if (size <= 0 || pos + 10 + size > body.size) break
                        val raw = body.copyOfRange(pos, pos + 10 + size)
                        if (id == "TRCK") {
                            totalTracks = parseTotalTracks(decodeId3Text(body, pos + 10, size))
                        }
                        if (id !in setOf("TIT2", "TPE1", "TALB", "TRCK")) preserved.add(raw)
                        pos += 10 + size
                    }
                }
                val footer = if (version == 4 && (flags and 0x10) != 0) 10 else 0
                audioStart = 10L + tagSize + footer
            }

            val outVersion = if (hasTag) version else 3
            val frames = ArrayList<ByteArray>()
            frames.addAll(preserved)
            val title = textFrame(outVersion, "TIT2", "TT2", fields.title)
            if (title != null) frames.add(title)
            val artist = textFrame(outVersion, "TPE1", "TP1", fields.artist)
            if (artist != null) frames.add(artist)
            val album = textFrame(outVersion, "TALB", "TAL", fields.album)
            if (album != null) frames.add(album)
            if (fields.trackNo > 0) {
                val text = if (totalTracks > 0) "${fields.trackNo}/$totalTracks" else fields.trackNo.toString()
                val track = textFrame(outVersion, "TRCK", "TRK", text)
                if (track != null) frames.add(track)
            }

            val tagBody = ByteArrayOutputStream()
            for (frame in frames) tagBody.write(frame)
            val bodyBytes = tagBody.toByteArray()

            BufferedOutputStream(FileOutputStream(output)).use { out ->
                if (bodyBytes.isNotEmpty()) {
                    if (bodyBytes.size > 0x0FFFFFFF) throw MetadataWriteException("Etiquetas grandes demais.")
                    val tagHeader = ByteArray(10)
                    tagHeader[0] = 'I'.code.toByte()
                    tagHeader[1] = 'D'.code.toByte()
                    tagHeader[2] = '3'.code.toByte()
                    tagHeader[3] = outVersion.toByte()
                    tagHeader[4] = 0
                    tagHeader[5] = 0
                    val sizeBytes = syncSafeBytes(bodyBytes.size)
                    System.arraycopy(sizeBytes, 0, tagHeader, 6, 4)
                    out.write(tagHeader)
                    out.write(bodyBytes)
                }
                copyRange(raf, out, audioStart, fileLength - audioStart)
            }
        }
    }

    private fun textFrame(version: Int, id24: String, id22: String, value: String): ByteArray? {
        if (value.isBlank()) return null
        val utf8 = version >= 4
        val encoding: Byte = if (utf8) 3 else 1
        val textBytes = if (utf8) {
            value.toByteArray(StandardCharsets.UTF_8)
        } else {
            val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
            val content = value.toByteArray(StandardCharsets.UTF_16LE)
            ByteArray(bom.size + content.size).also {
                System.arraycopy(bom, 0, it, 0, bom.size)
                System.arraycopy(content, 0, it, bom.size, content.size)
            }
        }
        val payload = ByteArray(1 + textBytes.size)
        payload[0] = encoding
        System.arraycopy(textBytes, 0, payload, 1, textBytes.size)
        return if (version == 2) {
            if (payload.size > 0xFFFFFF) throw MetadataWriteException("Campo de texto grande demais.")
            val frame = ByteArray(6 + payload.size)
            val id = id22.toByteArray(StandardCharsets.ISO_8859_1)
            System.arraycopy(id, 0, frame, 0, 3)
            frame[3] = ((payload.size ushr 16) and 0xFF).toByte()
            frame[4] = ((payload.size ushr 8) and 0xFF).toByte()
            frame[5] = (payload.size and 0xFF).toByte()
            System.arraycopy(payload, 0, frame, 6, payload.size)
            frame
        } else {
            val frame = ByteArray(10 + payload.size)
            val id = id24.toByteArray(StandardCharsets.ISO_8859_1)
            System.arraycopy(id, 0, frame, 0, 4)
            if (version == 4) {
                val sz = syncSafeBytes(payload.size)
                System.arraycopy(sz, 0, frame, 4, 4)
            } else {
                putBe32(frame, 4, payload.size)
            }
            frame[8] = 0
            frame[9] = 0
            System.arraycopy(payload, 0, frame, 10, payload.size)
            frame
        }
    }

    private fun decodeId3Text(body: ByteArray, offset: Int, size: Int): String {
        if (size <= 0 || offset >= body.size) return ""
        val encoding = body[offset].toInt() and 0xFF
        val start = offset + 1
        val end = minOf(offset + size, body.size)
        if (start >= end) return ""
        val charset = when (encoding) {
            0 -> StandardCharsets.ISO_8859_1
            1 -> StandardCharsets.UTF_16
            2 -> StandardCharsets.UTF_16BE
            3 -> StandardCharsets.UTF_8
            else -> StandardCharsets.ISO_8859_1
        }
        return String(body, start, end - start, charset).trimEnd('\u0000').substringBefore('\u0000').trim()
    }

    private fun parseTotalTracks(value: String): Int =
        value.substringAfter('/', "").trim().toIntOrNull()?.coerceAtLeast(0) ?: 0

    // -- FLAC / Vorbis comments ----------------------------------------------

    private fun writeFlac(input: File, output: File, fields: MetadataFields) {
        RandomAccessFile(input, "r").use { raf ->
            val length = raf.length()
            if (length < 8) throw MetadataWriteException("Arquivo FLAC inválido.")
            val magic = ByteArray(4)
            raf.readFully(magic)
            if (ascii(magic, 0, 4) != "fLaC") throw MetadataWriteException("Arquivo FLAC inválido.")

            val keptBlocks = ArrayList<Pair<Int, ByteArray>>()
            var vendor = "Love Your Song"
            var existingComments = ArrayList<String>()
            var foundComment = false
            var last = false
            var count = 0
            while (!last) {
                if (++count > 256) throw MetadataWriteException("Metadados FLAC inválidos.")
                val h = ByteArray(4)
                if (raf.read(h) != 4) throw MetadataWriteException("Metadados FLAC incompletos.")
                val b0 = h[0].toInt() and 0xFF
                last = (b0 and 0x80) != 0
                val type = b0 and 0x7F
                val blockLength = ((h[1].toInt() and 0xFF) shl 16) or
                    ((h[2].toInt() and 0xFF) shl 8) or
                    (h[3].toInt() and 0xFF)
                if (type == 127 || raf.filePointer + blockLength > length) {
                    throw MetadataWriteException("Metadados FLAC inválidos.")
                }
                val payload = ByteArray(blockLength)
                raf.readFully(payload)
                when (type) {
                    4 -> if (!foundComment) {
                        foundComment = true
                        val parsed = parseVorbisComment(payload)
                        if (parsed != null) {
                            if (parsed.first.isNotEmpty()) vendor = parsed.first
                            existingComments = ArrayList(parsed.second)
                        }
                    }
                    1, 127 -> Unit // padding é descartado; o comentário novo entra no fim
                    else -> keptBlocks.add(type to payload)
                }
            }
            val audioStart = raf.filePointer
            val newComment = buildVorbisComment(vendor, existingComments, fields)
            val allBlocks = ArrayList<Pair<Int, ByteArray>>(keptBlocks.size + 1)
            allBlocks.addAll(keptBlocks)
            allBlocks.add(4 to newComment)

            BufferedOutputStream(FileOutputStream(output)).use { out ->
                out.write("fLaC".toByteArray(StandardCharsets.ISO_8859_1))
                for ((index, block) in allBlocks.withIndex()) {
                    val (type, payload) = block
                    if (payload.size > 0xFFFFFF) throw MetadataWriteException("Bloco de metadados FLAC grande demais.")
                    val header = ByteArray(4)
                    header[0] = ((if (index == allBlocks.lastIndex) 0x80 else 0) or type).toByte()
                    header[1] = ((payload.size ushr 16) and 0xFF).toByte()
                    header[2] = ((payload.size ushr 8) and 0xFF).toByte()
                    header[3] = (payload.size and 0xFF).toByte()
                    out.write(header)
                    out.write(payload)
                }
                copyRange(raf, out, audioStart, length - audioStart)
            }
        }
    }

    private fun parseVorbisComment(payload: ByteArray): Pair<String, List<String>>? {
        var pos = 0
        if (payload.size < 8) return null
        val vendorLen = le32(payload, pos)
        pos += 4
        if (vendorLen < 0 || pos + vendorLen > payload.size) return null
        val vendor = String(payload, pos, vendorLen, StandardCharsets.UTF_8)
        pos += vendorLen
        if (pos + 4 > payload.size) return Pair(vendor, emptyList())
        val count = le32(payload, pos)
        pos += 4
        if (count < 0) return Pair(vendor, emptyList())
        val comments = ArrayList<String>()
        for (i in 0 until count) {
            if (pos + 4 > payload.size) break
            val len = le32(payload, pos)
            pos += 4
            if (len < 0 || pos + len > payload.size) break
            comments.add(String(payload, pos, len, StandardCharsets.UTF_8))
            pos += len
        }
        return Pair(vendor, comments)
    }

    private fun buildVorbisComment(vendor: String, existing: List<String>, fields: MetadataFields): ByteArray {
        val out = ByteArrayOutputStream()
        fun writeLe32(value: Int) {
            out.write(value and 0xFF)
            out.write((value ushr 8) and 0xFF)
            out.write((value ushr 16) and 0xFF)
            out.write((value ushr 24) and 0xFF)
        }
        val vendorBytes = vendor.toByteArray(StandardCharsets.UTF_8)
        writeLe32(vendorBytes.size)
        out.write(vendorBytes)

        val managed = setOf("TITLE", "ARTIST", "ALBUM", "TRACKNUMBER")
        val comments = ArrayList<String>()
        for (comment in existing) {
            val key = comment.substringBefore('=', "").trim().uppercase()
            if (key !in managed) comments.add(comment)
        }
        if (fields.title.isNotBlank()) comments.add("TITLE=${fields.title}")
        if (fields.artist.isNotBlank()) comments.add("ARTIST=${fields.artist}")
        if (fields.album.isNotBlank()) comments.add("ALBUM=${fields.album}")
        if (fields.trackNo > 0) comments.add("TRACKNUMBER=${fields.trackNo}")

        writeLe32(comments.size)
        for (comment in comments) {
            val bytes = comment.toByteArray(StandardCharsets.UTF_8)
            writeLe32(bytes.size)
            out.write(bytes)
        }
        return out.toByteArray()
    }

    // -- OGG / OPUS ----------------------------------------------------------

    private class OggPage(
        val bytes: ByteArray,
        val headerType: Int,
        val granule: Long,
        val serial: Int,
        val sequence: Int,
        val segments: IntArray,
        val payload: ByteArray,
    )

    private data class OggSegment(
        val value: Int,
        val offset: Int,
        val packetIndex: Int,
        val completesPacket: Boolean,
    )

    private val oggCrcTable: IntArray = IntArray(256) { index ->
        var r = index shl 24
        for (bit in 0 until 8) {
            r = if ((r and Int.MIN_VALUE) != 0) (r shl 1) xor 0x04C11DB7 else r shl 1
        }
        r
    }

    private fun oggCrc(data: ByteArray): Int {
        var crc = 0
        for (b in data) {
            crc = (crc shl 8) xor oggCrcTable[((crc ushr 24) xor (b.toInt() and 0xFF)) and 0xFF]
        }
        return crc
    }

    private fun readOggPage(raf: RandomAccessFile, length: Long): OggPage {
        if (raf.filePointer + 27 > length) throw MetadataWriteException("Arquivo Ogg inválido ou incompleto.")
        val head = ByteArray(27)
        raf.readFully(head)
        if (ascii(head, 0, 4) != "OggS" || (head[4].toInt() and 0xFF) != 0) {
            throw MetadataWriteException("Arquivo Ogg inválido.")
        }
        val segmentCount = head[26].toInt() and 0xFF
        val segmentTable = ByteArray(segmentCount)
        if (segmentCount > 0) raf.readFully(segmentTable)
        val segments = IntArray(segmentCount) { segmentTable[it].toInt() and 0xFF }
        val payloadSize = segments.sum()
        if (raf.filePointer + payloadSize > length) throw MetadataWriteException("Página Ogg incompleta.")
        val payload = ByteArray(payloadSize)
        if (payloadSize > 0) raf.readFully(payload)
        val bytes = ByteArray(27 + segmentCount + payloadSize)
        System.arraycopy(head, 0, bytes, 0, 27)
        System.arraycopy(segmentTable, 0, bytes, 27, segmentCount)
        System.arraycopy(payload, 0, bytes, 27 + segmentCount, payloadSize)
        return OggPage(
            bytes = bytes,
            headerType = head[5].toInt() and 0xFF,
            granule = le64(head, 6),
            serial = le32(head, 14),
            sequence = le32(head, 18),
            segments = segments,
            payload = payload,
        )
    }

    /** Consome uma página até completar `required` pacotes; devolve true se terminou no fim da página. */
    private fun consumeOggPage(
        page: OggPage,
        pending: ByteArrayOutputStream,
        packets: MutableList<ByteArray>,
        required: Int,
    ): Boolean {
        var payloadPos = 0
        for (i in page.segments.indices) {
            val segLen = page.segments[i]
            if (segLen > 0) pending.write(page.payload, payloadPos, segLen)
            payloadPos += segLen
            if (segLen < 255) {
                packets.add(pending.toByteArray())
                pending.reset()
                if (packets.size >= required) {
                    if (i != page.segments.lastIndex) {
                        throw MetadataWriteException("Estrutura de cabeçalhos Ogg incomum; não foi possível editar com segurança.")
                    }
                    return true
                }
            }
        }
        return false
    }

    private fun buildOggPages(packets: List<Pair<ByteArray, Long>>, serial: Int, startSequence: Int): List<ByteArray> {
        val segments = ArrayList<OggSegment>()
        for ((index, packet) in packets.withIndex()) {
            val data = packet.first
            var offset = 0
            var remaining = data.size
            while (remaining >= 255) {
                segments.add(OggSegment(255, offset, index, completesPacket = false))
                offset += 255
                remaining -= 255
            }
            segments.add(OggSegment(remaining, offset, index, completesPacket = true))
        }
        val pages = ArrayList<ByteArray>()
        var index = 0
        var sequence = startSequence
        while (index < segments.size) {
            val count = minOf(255, segments.size - index)
            val chunk = segments.subList(index, index + count)
            val continuation = index > 0 && !segments[index - 1].completesPacket
            var granule = -1L
            for (segment in chunk) {
                if (segment.completesPacket) granule = packets[segment.packetIndex].second
            }
            var payloadSize = 0
            for (segment in chunk) payloadSize += segment.value
            val page = ByteArray(27 + count + payloadSize)
            page[0] = 'O'.code.toByte()
            page[1] = 'g'.code.toByte()
            page[2] = 'g'.code.toByte()
            page[3] = 'S'.code.toByte()
            page[4] = 0
            page[5] = (if (continuation) 0x01 else 0).toByte()
            putLe64(page, 6, granule)
            putLe32(page, 14, serial)
            putLe32(page, 18, sequence)
            // checksum (22..25) fica zerado até o cálculo final
            page[26] = count.toByte()
            var write = 27
            for (segment in chunk) page[write++] = segment.value.toByte()
            for (segment in chunk) {
                if (segment.value > 0) {
                    System.arraycopy(packets[segment.packetIndex].first, segment.offset, page, write, segment.value)
                    write += segment.value
                }
            }
            putLe32(page, 22, oggCrc(page))
            pages.add(page)
            sequence++
            index += count
        }
        return pages
    }

    private fun writeOgg(input: File, output: File, fields: MetadataFields) {
        RandomAccessFile(input, "r").use { raf ->
            val length = raf.length()
            val page0 = readOggPage(raf, length)
            if ((page0.headerType and 0x02) == 0) throw MetadataWriteException("Arquivo Ogg inválido (sem página inicial).")
            val packets = ArrayList<ByteArray>()
            val pending = ByteArrayOutputStream()
            if (!consumeOggPage(page0, pending, packets, 1) || packets.size != 1) {
                throw MetadataWriteException("Estrutura de cabeçalhos Ogg incomum; não foi possível editar com segurança.")
            }
            val isOpus = startsWithBytes(packets[0], "OpusHead".toByteArray(StandardCharsets.ISO_8859_1))
            val vorbisMagic = byteArrayOf(1) + "vorbis".toByteArray(StandardCharsets.ISO_8859_1)
            val vorbisCommentMagic = byteArrayOf(3) + "vorbis".toByteArray(StandardCharsets.ISO_8859_1)
            val isVorbis = startsWithBytes(packets[0], vorbisMagic)
            if (!isOpus && !isVorbis) {
                throw MetadataWriteException("Somente arquivos OGG Vorbis e OPUS têm metadados editáveis. $SUPPORTED_HINT")
            }
            val serial = page0.serial
            val required = if (isOpus) 2 else 3
            var headerEnd = raf.filePointer
            while (packets.size < required) {
                if (headerEnd >= length) throw MetadataWriteException("Cabeçalhos Ogg incompletos.")
                val page = readOggPage(raf, length)
                headerEnd = raf.filePointer
                if (page.serial != serial || (page.headerType and 0x02) != 0) {
                    throw MetadataWriteException("Estrutura Ogg com múltiplos fluxos não é suportada para edição.")
                }
                if (consumeOggPage(page, pending, packets, required)) break
            }

            val commentPacket = packets[1]
            val prefix: ByteArray
            val commentStart: Int
            if (isOpus) {
                prefix = "OpusTags".toByteArray(StandardCharsets.ISO_8859_1)
                commentStart = prefix.size
                if (!startsWithBytes(commentPacket, prefix)) throw MetadataWriteException("Cabeçalho OpusTags inválido.")
            } else {
                prefix = vorbisCommentMagic
                commentStart = prefix.size
                if (!startsWithBytes(commentPacket, prefix)) throw MetadataWriteException("Cabeçalho de comentários Vorbis inválido.")
            }
            val parsed = parseVorbisComment(commentPacket.copyOfRange(commentStart, commentPacket.size))
                ?: throw MetadataWriteException("Comentários Ogg inválidos.")
            val vendor = parsed.first.ifEmpty { "Love Your Song" }
            val newCommentData = buildVorbisComment(vendor, parsed.second, fields)
            val newCommentPacket = ByteArrayOutputStream().apply {
                write(prefix)
                write(newCommentData)
                if (!isOpus) write(0x01) // bit de enquadramento do cabeçalho de comentários Vorbis
            }.toByteArray()

            val headerPackets = if (isOpus) {
                listOf(newCommentPacket to 0L)
            } else {
                listOf(newCommentPacket to 0L, packets[2] to 0L)
            }
            val newHeaderPages = buildOggPages(headerPackets, serial, 1)

            BufferedOutputStream(FileOutputStream(output)).use { out ->
                out.write(page0.bytes)
                for (page in newHeaderPages) out.write(page)
                raf.seek(headerEnd)
                var sequence = 1 + newHeaderPages.size
                while (raf.filePointer < length) {
                    val page = readOggPage(raf, length)
                    val bytes = page.bytes
                    putLe32(bytes, 18, sequence)
                    putLe32(bytes, 22, 0)
                    putLe32(bytes, 22, oggCrc(bytes))
                    out.write(bytes)
                    sequence++
                }
            }
        }
    }

    // -- M4A / MP4 (atoms) ---------------------------------------------------

    private class TopAtom(val offset: Long, val size: Long, val headerSize: Int, val type: String)
    private class MemAtom(val start: Int, val size: Int, val header: Int, val type: String) {
        val payloadStart: Int get() = start + header
        val end: Int get() = start + size
    }

    private fun writeMp4(input: File, output: File, fields: MetadataFields) {
        RandomAccessFile(input, "r").use { raf ->
            val length = raf.length()
            val atoms = readTopAtoms(raf, length)
            val moov = atoms.firstOrNull { it.type == "moov" }
                ?: throw MetadataWriteException("Arquivo MP4/M4A sem bloco de metadados (moov).")
            if (moov.size > 128L * 1024 * 1024) throw MetadataWriteException("Bloco moov grande demais para edição.")
            val oldMoov = ByteArray(moov.size.toInt())
            raf.seek(moov.offset)
            raf.readFully(oldMoov)
            val newMoov = rebuildMoov(oldMoov, fields)
            val delta = newMoov.size.toLong() - moov.size
            if (delta != 0L) {
                val oldMoovEnd = moov.offset + moov.size
                adjustChunkOffsets(newMoov, 8, newMoov.size, oldMoovEnd, delta)
            }

            BufferedOutputStream(FileOutputStream(output)).use { out ->
                for (atom in atoms) {
                    if (atom === moov) {
                        out.write(newMoov)
                    } else {
                        copyRange(raf, out, atom.offset, atom.size)
                    }
                }
                val covered = atoms.sumOf { it.size }
                if (covered < length) copyRange(raf, out, covered, length - covered)
            }
        }
    }

    private fun readTopAtoms(raf: RandomAccessFile, length: Long): List<TopAtom> {
        val result = ArrayList<TopAtom>()
        var pos = 0L
        var count = 0
        while (pos + 8 <= length && count++ < 100_000) {
            raf.seek(pos)
            val head = ByteArray(8)
            raf.readFully(head)
            var size = be32u(head, 0)
            val type = ascii(head, 4, 4)
            var header = 8
            if (size == 1L) {
                if (pos + 16 > length) throw MetadataWriteException("Arquivo MP4/M4A inválido.")
                val ext = ByteArray(8)
                raf.readFully(ext)
                size = be64u(ext, 0)
                header = 16
            } else if (size == 0L) {
                size = length - pos
            }
            if (size < header || pos + size > length) {
                throw MetadataWriteException("Arquivo MP4/M4A inválido.")
            }
            result.add(TopAtom(pos, size, header, type))
            pos += size
        }
        if (result.isEmpty()) throw MetadataWriteException("Arquivo MP4/M4A inválido.")
        return result
    }

    private fun parseAtoms(data: ByteArray, from: Int, to: Int): List<MemAtom> {
        val result = ArrayList<MemAtom>()
        var p = from
        var guard = 0
        while (p + 8 <= to && guard++ < 100_000) {
            var size = be32u(data, p)
            val type = ascii(data, p + 4, 4)
            var header = 8
            if (size == 1L) {
                if (p + 16 > to) break
                size = be64u(data, p + 8)
                header = 16
            } else if (size == 0L) {
                size = (to - p).toLong()
            }
            if (size < header || p + size > to) break
            result.add(MemAtom(p, size.toInt(), header, type))
            p += size.toInt()
        }
        return result
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val out = ByteArray(8 + payload.size)
        putBe32(out, 0, out.size)
        val t = type.toByteArray(StandardCharsets.ISO_8859_1)
        System.arraycopy(t, 0, out, 4, 4)
        System.arraycopy(payload, 0, out, 8, payload.size)
        return out
    }

    private fun rebuildMoov(moov: ByteArray, fields: MetadataFields): ByteArray {
        if (moov.size < 8 || ascii(moov, 4, 4) != "moov") {
            throw MetadataWriteException("Bloco moov inválido.")
        }
        val children = parseAtoms(moov, 8, moov.size)
        val udtaIndex = children.indexOfFirst { it.type == "udta" }
        val newUdta = box("udta", buildUdtaPayload(moov, children.getOrNull(udtaIndex), fields))
        val payload = ByteArrayOutputStream()
        if (udtaIndex >= 0) {
            for ((index, child) in children.withIndex()) {
                if (index == udtaIndex) payload.write(newUdta)
                else payload.write(moov, child.start, child.size)
            }
        } else {
            for (child in children) payload.write(moov, child.start, child.size)
            payload.write(newUdta)
        }
        return box("moov", payload.toByteArray())
    }

    private fun buildUdtaPayload(moov: ByteArray, udta: MemAtom?, fields: MetadataFields): ByteArray {
        val children = if (udta != null) parseAtoms(moov, udta.payloadStart, udta.end) else emptyList()
        val metaIndex = children.indexOfFirst { it.type == "meta" }
        val newMeta = box("meta", buildMetaPayload(moov, children.getOrNull(metaIndex), fields))
        val payload = ByteArrayOutputStream()
        if (metaIndex >= 0) {
            for ((index, child) in children.withIndex()) {
                if (index == metaIndex) payload.write(newMeta)
                else payload.write(moov, child.start, child.size)
            }
        } else {
            for (child in children) payload.write(moov, child.start, child.size)
            payload.write(newMeta)
        }
        return payload.toByteArray()
    }

    private fun buildMetaPayload(moov: ByteArray, meta: MemAtom?, fields: MetadataFields): ByteArray {
        val versionFlags = if (meta != null && meta.payloadStart + 4 <= meta.end) {
            moov.copyOfRange(meta.payloadStart, meta.payloadStart + 4)
        } else {
            ByteArray(4)
        }
        val children = if (meta != null) parseAtoms(moov, meta.payloadStart + 4, meta.end) else emptyList()
        val ilstIndex = children.indexOfFirst { it.type == "ilst" }
        val newIlst = buildIlst(moov, children.getOrNull(ilstIndex), fields)
        val payload = ByteArrayOutputStream()
        payload.write(versionFlags)
        if (ilstIndex >= 0) {
            for ((index, child) in children.withIndex()) {
                if (index == ilstIndex) payload.write(newIlst)
                else payload.write(moov, child.start, child.size)
            }
        } else {
            if (children.none { it.type == "hdlr" }) payload.write(metaHandlerBox())
            for (child in children) payload.write(moov, child.start, child.size)
            payload.write(newIlst)
        }
        return payload.toByteArray()
    }

    private fun metaHandlerBox(): ByteArray {
        val payload = ByteArray(24)
        // version/flags e pre_defined ficam zerados; handler_type = "mdir"; reserved[0] = "appl".
        System.arraycopy("mdir".toByteArray(StandardCharsets.ISO_8859_1), 0, payload, 8, 4)
        System.arraycopy("appl".toByteArray(StandardCharsets.ISO_8859_1), 0, payload, 12, 4)
        return box("hdlr", payload)
    }

    private fun buildIlst(moov: ByteArray, ilst: MemAtom?, fields: MetadataFields): ByteArray {
        val items = if (ilst != null) parseAtoms(moov, ilst.payloadStart, ilst.end) else emptyList()
        val values = linkedMapOf(
            "\u00A9nam" to fields.title,
            "\u00A9ART" to fields.artist,
            "\u00A9alb" to fields.album,
        )
        var totalTracks = 0
        for (item in items) {
            if (item.type == "trkn") {
                val data = parseAtoms(moov, item.payloadStart, item.end).firstOrNull { it.type == "data" }
                if (data != null) {
                    val payloadStart = data.payloadStart + 8
                    if (payloadStart + 6 <= data.end) {
                        totalTracks = ((moov[payloadStart + 4].toInt() and 0xFF) shl 8) or
                            (moov[payloadStart + 5].toInt() and 0xFF)
                    }
                }
            }
        }
        val payload = ByteArrayOutputStream()
        val emitted = HashSet<String>()
        for (item in items) {
            if (item.type in values.keys) {
                if (emitted.add(item.type)) {
                    val text = values.getValue(item.type)
                    if (text.isNotBlank()) payload.write(textItem(item.type, text))
                }
            } else if (item.type == "trkn") {
                if (emitted.add(item.type) && fields.trackNo > 0) {
                    payload.write(trackItem(fields.trackNo, totalTracks))
                }
            } else {
                payload.write(moov, item.start, item.size)
            }
        }
        for ((type, text) in values) {
            if (type !in emitted && text.isNotBlank()) payload.write(textItem(type, text))
        }
        if ("trkn" !in emitted && fields.trackNo > 0) {
            payload.write(trackItem(fields.trackNo, totalTracks))
        }
        return box("ilst", payload.toByteArray())
    }

    private fun textItem(type: String, text: String): ByteArray {
        val dataPayload = ByteArrayOutputStream()
        val flags = ByteArray(4)
        putBe32(flags, 0, 1) // tipo 1 = UTF-8
        dataPayload.write(flags)
        dataPayload.write(ByteArray(4)) // locale
        dataPayload.write(text.toByteArray(StandardCharsets.UTF_8))
        return box(type, box("data", dataPayload.toByteArray()))
    }

    private fun trackItem(trackNo: Int, totalTracks: Int): ByteArray {
        val dataPayload = ByteArrayOutputStream()
        val flags = ByteArray(4) // tipo 0 = implícito (binário)
        dataPayload.write(flags)
        dataPayload.write(ByteArray(4)) // locale
        val value = ByteArray(8)
        value[2] = ((trackNo ushr 8) and 0xFF).toByte()
        value[3] = (trackNo and 0xFF).toByte()
        value[4] = ((totalTracks ushr 8) and 0xFF).toByte()
        value[5] = (totalTracks and 0xFF).toByte()
        dataPayload.write(value)
        return box("trkn", box("data", dataPayload.toByteArray()))
    }

    private val offsetContainers = setOf("moov", "trak", "mdia", "minf", "stbl", "edts", "udta", "mvex", "moof", "traf", "mfra")

    private fun adjustChunkOffsets(data: ByteArray, from: Int, to: Int, oldMoovEnd: Long, delta: Long) {
        for (atom in parseAtoms(data, from, to)) {
            when (atom.type) {
                "stco" -> {
                    if (atom.payloadStart + 8 > atom.end) continue
                    val count = be32(data, atom.payloadStart + 4)
                    val entriesStart = atom.payloadStart + 8
                    if (count < 0 || entriesStart + count.toLong() * 4 > atom.end) continue
                    for (i in 0 until count) {
                        val p = entriesStart + i * 4
                        val offset = be32u(data, p)
                        if (offset >= oldMoovEnd) {
                            val shifted = offset + delta
                            if (shifted < 0 || shifted > 0xFFFFFFFFL) {
                                throw MetadataWriteException("Arquivo MP4/M4A grande demais para atualizar os deslocamentos.")
                            }
                            putBe32(data, p, shifted.toInt())
                        }
                    }
                }
                "co64" -> {
                    if (atom.payloadStart + 8 > atom.end) continue
                    val count = be32(data, atom.payloadStart + 4)
                    val entriesStart = atom.payloadStart + 8
                    if (count < 0 || entriesStart + count.toLong() * 8 > atom.end) continue
                    for (i in 0 until count) {
                        val p = entriesStart + i * 8
                        val offset = be64u(data, p)
                        if (offset >= oldMoovEnd) {
                            val shifted = offset + delta
                            if (shifted < 0) throw MetadataWriteException("Deslocamento inválido no arquivo MP4/M4A.")
                            putBe64(data, p, shifted)
                        }
                    }
                }
                "meta" -> adjustChunkOffsets(data, atom.payloadStart + 4, atom.end, oldMoovEnd, delta)
                else -> if (atom.type in offsetContainers) {
                    adjustChunkOffsets(data, atom.payloadStart, atom.end, oldMoovEnd, delta)
                }
            }
        }
    }
}
