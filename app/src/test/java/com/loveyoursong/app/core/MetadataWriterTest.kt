package com.loveyoursong.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

class MetadataWriterTest {

    private fun tempFile(name: String): File =
        Files.createTempFile("lys-meta-", "-$name").toFile()

    private fun be16(value: Int) = byteArrayOf(((value ushr 8) and 0xFF).toByte(), (value and 0xFF).toByte())

    private fun be32(value: Int) = byteArrayOf(
        ((value ushr 24) and 0xFF).toByte(),
        ((value ushr 16) and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
        (value and 0xFF).toByte(),
    )

    private fun le32(value: Int) = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
        ((value ushr 16) and 0xFF).toByte(),
        ((value ushr 24) and 0xFF).toByte(),
    )

    private fun syncSafe(value: Int) = byteArrayOf(
        ((value shr 21) and 0x7F).toByte(),
        ((value shr 14) and 0x7F).toByte(),
        ((value shr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )

    private fun bytes(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (p in parts) out.write(p)
        return out.toByteArray()
    }

    private fun ascii(text: String) = text.toByteArray(StandardCharsets.ISO_8859_1)

    private fun id3v23Frame(id: String, payload: ByteArray): ByteArray =
        bytes(ascii(id), be32(payload.size), byteArrayOf(0, 0), payload)

    private fun id3TextPayload(text: String, utf8: Boolean = false): ByteArray =
        if (utf8) bytes(byteArrayOf(3), text.toByteArray(StandardCharsets.UTF_8))
        else bytes(byteArrayOf(1, 0xFF.toByte(), 0xFE.toByte()), text.toByteArray(StandardCharsets.UTF_16LE))

    private class Id3Frame(val id: String, val payload: ByteArray)

    private fun parseId3(data: ByteArray): Pair<Int, List<Id3Frame>> {
        assertEquals("ID3", String(data, 0, 3, StandardCharsets.ISO_8859_1))
        val version = data[3].toInt() and 0xFF
        val size = ((data[6].toInt() and 0x7F) shl 21) or ((data[7].toInt() and 0x7F) shl 14) or
            ((data[8].toInt() and 0x7F) shl 7) or (data[9].toInt() and 0x7F)
        val frames = ArrayList<Id3Frame>()
        var p = 10
        val end = 10 + size
        while (p + (if (version == 2) 6 else 10) <= end) {
            val idLen = if (version == 2) 3 else 4
            val id = String(data, p, idLen, StandardCharsets.ISO_8859_1)
            if (id[0] == '\u0000') break
            val frameSize = if (version == 2) {
                ((data[p + 3].toInt() and 0xFF) shl 16) or ((data[p + 4].toInt() and 0xFF) shl 8) or
                    (data[p + 5].toInt() and 0xFF)
            } else if (version == 4) {
                ((data[p + 4].toInt() and 0x7F) shl 21) or ((data[p + 5].toInt() and 0x7F) shl 14) or
                    ((data[p + 6].toInt() and 0x7F) shl 7) or (data[p + 7].toInt() and 0x7F)
            } else {
                val value = ((data[p + 4].toLong() and 0xFF) shl 24) or
                    ((data[p + 5].toLong() and 0xFF) shl 16) or
                    ((data[p + 6].toLong() and 0xFF) shl 8) or
                    (data[p + 7].toLong() and 0xFF)
                value.toInt()
            }
            val header = if (version == 2) 6 else 10
            frames.add(Id3Frame(id, data.copyOfRange(p + header, p + header + frameSize)))
            p += header + frameSize
        }
        return version to frames
    }

    private fun id3Text(payload: ByteArray): String {
        val encoding = payload[0].toInt() and 0xFF
        val charset = when (encoding) {
            0 -> StandardCharsets.ISO_8859_1
            1 -> StandardCharsets.UTF_16
            2 -> StandardCharsets.UTF_16BE
            else -> StandardCharsets.UTF_8
        }
        return String(payload, 1, payload.size - 1, charset).trimEnd('\u0000')
    }

    @Test
    fun mp3RewritesTagsAndPreservesCoverLyricsAndAudio() {
        val uslt = id3v23Frame("USLT", bytes(byteArrayOf(3), ascii("eng"), byteArrayOf(0), ascii("letra teste")))
        val apic = id3v23Frame("APIC", bytes(byteArrayOf(0), ascii("image/jpeg"), byteArrayOf(0, 3, 0), byteArrayOf(1, 2, 3, 4)))
        val body = bytes(
            id3v23Frame("TIT2", id3TextPayload("Velho")),
            id3v23Frame("TPE1", id3TextPayload("Artista velho")),
            id3v23Frame("TALB", id3TextPayload("Álbum velho")),
            id3v23Frame("TRCK", id3TextPayload("3/12")),
            uslt,
            apic,
        )
        val originalAudio = "AUDIO-ORIGINAL-123456".toByteArray(StandardCharsets.ISO_8859_1)
        val input = tempFile("in.mp3")
        val output = tempFile("out.mp3")
        input.writeBytes(bytes(ascii("ID3"), byteArrayOf(3, 0, 0), syncSafe(body.size), body, originalAudio))

        MetadataWriter.write(input, output, MetadataFields("Novo Título", "Novo Artista", "Novo Álbum", 4), "mp3")

        val result = output.readBytes()
        val (version, frames) = parseId3(result)
        assertEquals(3, version)
        val byId = frames.associateBy { it.id }
        assertEquals("Novo Título", id3Text(byId.getValue("TIT2").payload))
        assertEquals("Novo Artista", id3Text(byId.getValue("TPE1").payload))
        assertEquals("Novo Álbum", id3Text(byId.getValue("TALB").payload))
        assertEquals("4/12", id3Text(byId.getValue("TRCK").payload))
        assertArrayEquals(uslt.copyOfRange(10, uslt.size), byId.getValue("USLT").payload)
        assertArrayEquals(apic.copyOfRange(10, apic.size), byId.getValue("APIC").payload)
        val tagSize = ((result[6].toInt() and 0x7F) shl 21) or ((result[7].toInt() and 0x7F) shl 14) or
            ((result[8].toInt() and 0x7F) shl 7) or (result[9].toInt() and 0x7F)
        assertArrayEquals(originalAudio, result.copyOfRange(10 + tagSize, result.size))
        input.delete()
        output.delete()
    }

    @Test
    fun mp3CreatesTagWhenMissingAndCanClearFields() {
        val audio = "MPEG-FRAME-DATA".toByteArray(StandardCharsets.ISO_8859_1)
        val input = tempFile("in2.mp3")
        val output = tempFile("out2.mp3")
        input.writeBytes(audio)

        MetadataWriter.write(input, output, MetadataFields("Só título", "", "", 0), "mp3")
        val result = output.readBytes()
        val (version, frames) = parseId3(result)
        assertEquals(3, version)
        assertEquals(setOf("TIT2"), frames.map { it.id }.toSet())
        assertEquals("Só título", id3Text(frames.first().payload))

        val emptyOut = tempFile("out3.mp3")
        MetadataWriter.write(output, emptyOut, MetadataFields("", "", "", 0), "mp3")
        assertArrayEquals(audio, emptyOut.readBytes())

        input.delete()
        output.delete()
        emptyOut.delete()
    }

    @Test
    fun mp3KeepsId3v24WithUtf8() {
        val body = bytes(id3v23Frame("TIT2", id3TextPayload("Old", utf8 = true)))
        // Converte o frame para v2.4 (tamanho syncsafe).
        val payload = id3TextPayload("Old", utf8 = true)
        val frame24 = bytes(ascii("TIT2"), syncSafe(payload.size), byteArrayOf(0, 0), payload)
        val input = tempFile("in24.mp3")
        val output = tempFile("out24.mp3")
        input.writeBytes(bytes(ascii("ID3"), byteArrayOf(4, 0, 0), syncSafe(frame24.size), frame24, "abc".toByteArray()))
        assertTrue(body.isNotEmpty())

        MetadataWriter.write(input, output, MetadataFields("Coração", "Ação", "Verão", 2), "mp3")
        val result = output.readBytes()
        val (version, frames) = parseId3(result)
        assertEquals(4, version)
        assertEquals("Coração", id3Text(frames.first { it.id == "TIT2" }.payload))
        assertEquals("2", id3Text(frames.first { it.id == "TRCK" }.payload))
        assertEquals("abc", String(result.copyOfRange(result.size - 3, result.size), StandardCharsets.ISO_8859_1))
        input.delete()
        output.delete()
    }

    private fun vorbisComment(vendor: String, comments: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        val vendorBytes = vendor.toByteArray(StandardCharsets.UTF_8)
        out.write(le32(vendorBytes.size))
        out.write(vendorBytes)
        out.write(le32(comments.size))
        for (comment in comments) {
            val b = comment.toByteArray(StandardCharsets.UTF_8)
            out.write(le32(b.size))
            out.write(b)
        }
        return out.toByteArray()
    }

    private fun parseVorbis(payload: ByteArray): Pair<String, List<String>> {
        var p = 0
        fun readLe(): Int {
            val v = (payload[p].toInt() and 0xFF) or ((payload[p + 1].toInt() and 0xFF) shl 8) or
                ((payload[p + 2].toInt() and 0xFF) shl 16) or ((payload[p + 3].toInt() and 0xFF) shl 24)
            p += 4
            return v
        }
        val vendorLen = readLe()
        val vendor = String(payload, p, vendorLen, StandardCharsets.UTF_8)
        p += vendorLen
        val count = readLe()
        val comments = ArrayList<String>()
        repeat(count) {
            val len = readLe()
            comments.add(String(payload, p, len, StandardCharsets.UTF_8))
            p += len
        }
        return vendor to comments
    }

    private fun flacBlock(type: Int, last: Boolean, payload: ByteArray): ByteArray =
        bytes(
            byteArrayOf(((if (last) 0x80 else 0) or type).toByte(), ((payload.size ushr 16) and 0xFF).toByte(), ((payload.size ushr 8) and 0xFF).toByte(), (payload.size and 0xFF).toByte()),
            payload,
        )

    @Test
    fun flacRewritesCommentsAndPreservesOtherBlocksAndAudio() {
        val streamInfo = ByteArray(34) { it.toByte() }
        val padding = ByteArray(8)
        val comment = vorbisComment(
            "Vendor Original",
            listOf("TITLE=Velho", "ARTIST=Velho Artista", "ALBUM=Velho Álbum", "TRACKNUMBER=1", "LYRICS=letra", "REPLAYGAIN_TRACK_GAIN=-3 dB"),
        )
        val audio = "FLAC-AUDIO-FRAMES".toByteArray(StandardCharsets.ISO_8859_1)
        val input = tempFile("in.flac")
        val output = tempFile("out.flac")
        input.writeBytes(
            bytes(
                ascii("fLaC"),
                flacBlock(0, false, streamInfo),
                flacBlock(4, false, comment),
                flacBlock(1, true, padding),
                audio,
            ),
        )

        MetadataWriter.write(input, output, MetadataFields("Novo", "Novo Artista", "Novo Álbum", 7), "flac")

        val data = output.readBytes()
        assertEquals("fLaC", String(data, 0, 4, StandardCharsets.ISO_8859_1))
        var p = 4
        var last = false
        var sawStreamInfo = false
        var newComment: Pair<String, List<String>>? = null
        while (!last) {
            val b0 = data[p].toInt() and 0xFF
            last = (b0 and 0x80) != 0
            val type = b0 and 0x7F
            val len = ((data[p + 1].toInt() and 0xFF) shl 16) or ((data[p + 2].toInt() and 0xFF) shl 8) or (data[p + 3].toInt() and 0xFF)
            val payload = data.copyOfRange(p + 4, p + 4 + len)
            if (type == 0) {
                sawStreamInfo = true
                assertArrayEquals(streamInfo, payload)
            }
            if (type == 4) newComment = parseVorbis(payload)
            p += 4 + len
        }
        assertTrue(sawStreamInfo)
        val (vendor, comments) = assertNotNull(newComment).let { newComment!! }
        assertEquals("Vendor Original", vendor)
        assertTrue("TITLE=Novo" in comments)
        assertTrue("ARTIST=Novo Artista" in comments)
        assertTrue("ALBUM=Novo Álbum" in comments)
        assertTrue("TRACKNUMBER=7" in comments)
        assertTrue("LYRICS=letra" in comments)
        assertTrue("REPLAYGAIN_TRACK_GAIN=-3 dB" in comments)
        assertFalse(comments.any { it == "TITLE=Velho" || it == "TRACKNUMBER=1" })
        assertArrayEquals(audio, data.copyOfRange(p, data.size))
        input.delete()
        output.delete()
    }

    private fun atom(type: String, payload: ByteArray): ByteArray =
        bytes(be32(8 + payload.size), ascii(type), payload)

    private fun dataAtom(typeIndicator: Int, payload: ByteArray): ByteArray =
        atom("data", bytes(be32(typeIndicator), ByteArray(4), payload))

    private fun textItem(type: String, text: String): ByteArray =
        atom(type, dataAtom(1, text.toByteArray(StandardCharsets.UTF_8)))

    private fun trackItem(track: Int, total: Int): ByteArray =
        atom("trkn", dataAtom(0, bytes(ByteArray(2), be16(track), be16(total), ByteArray(2))))

    private inner class Mp4Atom(val type: String, val payload: ByteArray, val raw: ByteArray) {
        val children: List<Mp4Atom> by lazy {
            if (type == "meta") parse(raw.copyOfRange(12, raw.size))
            else parse(raw.copyOfRange(8, raw.size))
        }
    }

    private fun parse(data: ByteArray): List<Mp4Atom> {
        val out = ArrayList<Mp4Atom>()
        var p = 0
        while (p + 8 <= data.size) {
            val size = ((data[p].toLong() and 0xFF) shl 24 or ((data[p + 1].toLong() and 0xFF) shl 16) or
                ((data[p + 2].toLong() and 0xFF) shl 8) or (data[p + 3].toLong() and 0xFF)).toInt()
            if (size < 8 || p + size > data.size) break
            val raw = data.copyOfRange(p, p + size)
            val type = String(data, p + 4, 4, StandardCharsets.ISO_8859_1)
            out.add(Mp4Atom(type, data.copyOfRange(p + 8, p + size), raw))
            p += size
        }
        return out
    }

    private fun itemText(item: Mp4Atom): String {
        val data = item.children.first()
        return String(data.payload, 8, data.payload.size - 8, StandardCharsets.UTF_8)
    }

    private fun buildM4a(moovFirst: Boolean): ByteArray {
        val oldIlst = atom(
            "ilst",
            bytes(
                textItem("\u00A9nam", "Velho"),
                textItem("\u00A9ART", "Artista Velho"),
                trackItem(3, 10),
                atom("\u00A9lyr", dataAtom(1, "letra preservada".toByteArray(StandardCharsets.UTF_8))),
                atom("covr", dataAtom(13, byteArrayOf(1, 2, 3))),
            ),
        )
        val meta = atom("meta", bytes(ByteArray(4), atom("hdlr", ByteArray(24)), oldIlst))
        val udta = atom("udta", meta)
        val mdatPayload = "M4A-AUDIO-DATA-0123456789".toByteArray(StandardCharsets.ISO_8859_1)
        val ftyp = atom("ftyp", ascii("M4A \u0000\u0000\u0000\u0000M4A mp42isom"))

        fun makeMoov(stcoOffset: Int): ByteArray {
            val stco = atom("stco", bytes(byteArrayOf(0, 0, 0, 0), be32(1), be32(stcoOffset)))
            val stbl = atom("stbl", stco)
            val minf = atom("minf", stbl)
            val mdia = atom("mdia", minf)
            val trak = atom("trak", mdia)
            return atom("moov", bytes(trak, udta))
        }

        val mdat = atom("mdat", mdatPayload)
        return if (moovFirst) {
            val placeholder = makeMoov(0)
            val chunkOffset = ftyp.size + placeholder.size + 8
            val moov = makeMoov(chunkOffset)
            bytes(ftyp, moov, mdat)
        } else {
            val moov = makeMoov(0)
            bytes(ftyp, mdat, moov)
        }
    }

    @Test
    fun mp4RewritesIlstUpdatesChunkOffsetsAndPreservesOtherAtoms() {
        val input = tempFile("in.m4a")
        val output = tempFile("out.m4a")
        input.writeBytes(buildM4a(moovFirst = true))
        val mdatPayload = "M4A-AUDIO-DATA-0123456789".toByteArray(StandardCharsets.ISO_8859_1)

        MetadataWriter.write(input, output, MetadataFields("Título Novo", "Artista Novo", "Álbum Novo", 5), "m4a")

        val atoms = parse(output.readBytes())
        assertEquals(listOf("ftyp", "moov", "mdat"), atoms.map { it.type })
        val moov = atoms[1]
        val moovChildren = parse(moov.raw.copyOfRange(8, moov.raw.size))
        val udta = moovChildren.first { it.type == "udta" }
        val meta = parse(udta.raw.copyOfRange(8, udta.raw.size)).first { it.type == "meta" }
        val ilst = parse(meta.raw.copyOfRange(12, meta.raw.size)).first { it.type == "ilst" }
        val items = parse(ilst.raw.copyOfRange(8, ilst.raw.size)).associateBy { it.type }
        assertEquals("Título Novo", itemText(items.getValue("\u00A9nam")))
        assertEquals("Artista Novo", itemText(items.getValue("\u00A9ART")))
        assertEquals("Álbum Novo", itemText(items.getValue("\u00A9alb")))
        assertNotNull(items["\u00A9lyr"])
        assertNotNull(items["covr"])
        val trknData = items.getValue("trkn").children.first()
        val trackPayload = trknData.payload.copyOfRange(8, trknData.payload.size)
        assertEquals(5, ((trackPayload[2].toInt() and 0xFF) shl 8) or (trackPayload[3].toInt() and 0xFF))
        assertEquals(10, ((trackPayload[4].toInt() and 0xFF) shl 8) or (trackPayload[5].toInt() and 0xFF))

        // O offset do chunk precisa acompanhar o novo tamanho do moov (faststart: moov antes do mdat).
        val trak = moovChildren.first { it.type == "trak" }
        val mdia = parse(trak.raw.copyOfRange(8, trak.raw.size)).first { it.type == "mdia" }
        val minf = parse(mdia.raw.copyOfRange(8, mdia.raw.size)).first { it.type == "minf" }
        val stbl = parse(minf.raw.copyOfRange(8, minf.raw.size)).first { it.type == "stbl" }
        val stco = parse(stbl.raw.copyOfRange(8, stbl.raw.size)).first { it.type == "stco" }
        val chunkOffset = ((stco.payload[8].toLong() and 0xFF) shl 24 or ((stco.payload[9].toLong() and 0xFF) shl 16) or
            ((stco.payload[10].toLong() and 0xFF) shl 8) or (stco.payload[11].toLong() and 0xFF)).toInt()
        assertEquals(atoms[0].raw.size + moov.raw.size + 8, chunkOffset)
        assertArrayEquals(mdatPayload, atoms[2].raw.copyOfRange(8, atoms[2].raw.size))
        input.delete()
        output.delete()
    }

    @Test
    fun mp4AtEndDoesNotShiftChunkOffsets() {
        val input = tempFile("in2.m4a")
        val output = tempFile("out2.m4a")
        input.writeBytes(buildM4a(moovFirst = false))

        MetadataWriter.write(input, output, MetadataFields("Outro", "Outro Artista", "", 0), "m4a")

        val atoms = parse(output.readBytes())
        assertEquals(listOf("ftyp", "mdat", "moov"), atoms.map { it.type })
        val moovChildren = parse(atoms[2].raw.copyOfRange(8, atoms[2].raw.size))
        val trak = moovChildren.first { it.type == "trak" }
        val mdia = parse(trak.raw.copyOfRange(8, trak.raw.size)).first { it.type == "mdia" }
        val minf = parse(mdia.raw.copyOfRange(8, mdia.raw.size)).first { it.type == "minf" }
        val stbl = parse(minf.raw.copyOfRange(8, minf.raw.size)).first { it.type == "stbl" }
        val stco = parse(stbl.raw.copyOfRange(8, stbl.raw.size)).first { it.type == "stco" }
        val chunkOffset = ((stco.payload[8].toLong() and 0xFF) shl 24 or ((stco.payload[9].toLong() and 0xFF) shl 16) or
            ((stco.payload[10].toLong() and 0xFF) shl 8) or (stco.payload[11].toLong() and 0xFF)).toInt()
        assertEquals(0, chunkOffset) // nenhum ajuste quando o mdat vem antes do moov
        input.delete()
        output.delete()
    }

    private fun testLe32(data: ByteArray, pos: Int): Int =
        (data[pos].toInt() and 0xFF) or ((data[pos + 1].toInt() and 0xFF) shl 8) or
            ((data[pos + 2].toInt() and 0xFF) shl 16) or ((data[pos + 3].toInt() and 0xFF) shl 24)

    private fun testPutLe32(data: ByteArray, pos: Int, value: Int) {
        data[pos] = (value and 0xFF).toByte()
        data[pos + 1] = ((value ushr 8) and 0xFF).toByte()
        data[pos + 2] = ((value ushr 16) and 0xFF).toByte()
        data[pos + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun testPutLe64(data: ByteArray, pos: Int, value: Long) {
        for (i in 0 until 8) data[pos + i] = ((value ushr (i * 8)) and 0xFF).toByte()
    }

    private fun testOggCrc(data: ByteArray): Int {
        val table = IntArray(256) { index ->
            var r = index shl 24
            repeat(8) {
                r = if ((r and Int.MIN_VALUE) != 0) (r shl 1) xor 0x04C11DB7 else r shl 1
            }
            r
        }
        var crc = 0
        for (b in data) crc = (crc shl 8) xor table[((crc ushr 24) xor (b.toInt() and 0xFF)) and 0xFF]
        return crc
    }

    private fun makeOggPage(
        headerType: Int,
        granule: Long,
        serial: Int,
        seq: Int,
        segments: List<Int>,
        payload: ByteArray,
    ): ByteArray {
        val page = ByteArray(27 + segments.size + payload.size)
        "OggS".toByteArray(StandardCharsets.ISO_8859_1).copyInto(page, 0)
        page[5] = headerType.toByte()
        testPutLe64(page, 6, granule)
        testPutLe32(page, 14, serial)
        testPutLe32(page, 18, seq)
        page[26] = segments.size.toByte()
        for ((i, seg) in segments.withIndex()) page[27 + i] = seg.toByte()
        payload.copyInto(page, 27 + segments.size)
        testPutLe32(page, 22, testOggCrc(page))
        return page
    }

    private fun splitOggPages(data: ByteArray): List<ByteArray> {
        val pages = ArrayList<ByteArray>()
        var p = 0
        while (p < data.size) {
            assertEquals("OggS", String(data, p, 4, StandardCharsets.ISO_8859_1))
            val segCount = data[p + 26].toInt() and 0xFF
            var payloadSize = 0
            for (i in 0 until segCount) payloadSize += data[p + 27 + i].toInt() and 0xFF
            val size = 27 + segCount + payloadSize
            val page = data.copyOfRange(p, p + size)
            // CRC armazenado confere com o conteúdo da página.
            val stored = testLe32(page, 22)
            val copy = page.copyOf()
            testPutLe32(copy, 22, 0)
            assertEquals(stored, testOggCrc(copy))
            pages.add(page)
            p += size
        }
        return pages
    }

    private fun oggPayload(page: ByteArray): ByteArray {
        val segCount = page[26].toInt() and 0xFF
        return page.copyOfRange(27 + segCount, page.size)
    }

    @Test
    fun opusReplacesCommentAndRenumbersAudioPages() {
        val serial = 0x12345678
        val opusHead = bytes(ascii("OpusHead"), ByteArray(11) { it.toByte() })
        val oldTags = bytes(
            ascii("OpusTags"),
            vorbisComment("Vendor Opus", listOf("TITLE=Velho", "ARTIST=Velho", "LYRICS=letra opus")),
        )
        val page0 = makeOggPage(0x02, 0, serial, 0, listOf(opusHead.size), opusHead)
        val page1 = makeOggPage(0, 0, serial, 1, listOf(oldTags.size), oldTags)
        val audio1 = byteArrayOf(0x78, 1, 2, 3)
        val audio2 = byteArrayOf(0x78, 4, 5, 6, 7)
        val audioPage = makeOggPage(0x04, 96_000, serial, 2, listOf(audio1.size, audio2.size), bytes(audio1, audio2))
        val input = tempFile("in.opus")
        val output = tempFile("out.opus")
        input.writeBytes(bytes(page0, page1, audioPage))

        val longTitle = "Título ".repeat(40).trim()
        MetadataWriter.write(input, output, MetadataFields(longTitle, "Artista Novo", "Álbum Novo", 3), "opus")

        val pages = splitOggPages(output.readBytes())
        assertEquals(3, pages.size)
        assertArrayEquals(page0, pages[0])
        val newHeader = pages[1]
        assertEquals(1, testLe32(newHeader, 18))
        // Granule da página de comentários é zero.
        val granule = (0 until 8).fold(0L) { acc, i -> acc or ((newHeader[6 + i].toLong() and 0xFF) shl (i * 8)) }
        assertEquals(0L, granule)
        val tags = oggPayload(newHeader)
        assertTrue(String(tags, 0, 8, StandardCharsets.ISO_8859_1) == "OpusTags")
        val (vendor, comments) = parseVorbis(tags.copyOfRange(8, tags.size))
        assertEquals("Vendor Opus", vendor)
        assertTrue("TITLE=$longTitle" in comments)
        assertTrue("ARTIST=Artista Novo" in comments)
        assertTrue("ALBUM=Álbum Novo" in comments)
        assertTrue("TRACKNUMBER=3" in comments)
        assertTrue("LYRICS=letra opus" in comments)
        val newAudio = pages[2]
        assertEquals(2, testLe32(newAudio, 18))
        assertEquals(0x04, newAudio[5].toInt() and 0xFF)
        assertArrayEquals(bytes(audio1, audio2), oggPayload(newAudio))
        val newGranule = (0 until 8).fold(0L) { acc, i -> acc or ((newAudio[6 + i].toLong() and 0xFF) shl (i * 8)) }
        assertEquals(96_000L, newGranule)
        input.delete()
        output.delete()
    }

    @Test
    fun vorbisReplacesCommentAndKeepsSetupHeader() {
        val serial = 0x0A0B0C0D
        val idHeader = bytes(byteArrayOf(1), ascii("vorbis"), ByteArray(20) { (it * 3).toByte() })
        val oldComment = bytes(
            byteArrayOf(3),
            ascii("vorbis"),
            vorbisComment("Vendor Vorbis", listOf("TITLE=Velho", "LYRICS=letra vorbis")),
            byteArrayOf(1),
        )
        val setup = bytes(byteArrayOf(5), ascii("vorbis"), ByteArray(12) { (it + 7).toByte() })
        val page0 = makeOggPage(0x02, 0, serial, 0, listOf(idHeader.size), idHeader)
        val page1 = makeOggPage(0, 0, serial, 1, listOf(oldComment.size, setup.size), bytes(oldComment, setup))
        val audio = byteArrayOf(0x11, 0x22, 0x33, 0x44, 0x55)
        val audioPage = makeOggPage(0x04, 44_100, serial, 2, listOf(audio.size), audio)
        val input = tempFile("in.ogg")
        val output = tempFile("out.ogg")
        input.writeBytes(bytes(page0, page1, audioPage))

        MetadataWriter.write(input, output, MetadataFields("Novo Vorbis", "Novo Artista", "", 0), "ogg")

        val pages = splitOggPages(output.readBytes())
        assertEquals(3, pages.size)
        assertArrayEquals(page0, pages[0])
        val newHeader = pages[1]
        assertEquals(1, testLe32(newHeader, 18))
        val segCount = newHeader[26].toInt() and 0xFF
        assertEquals(2, segCount)
        val payload = oggPayload(newHeader)
        val commentSize = newHeader[27].toInt() and 0xFF
        val newComment = payload.copyOfRange(0, commentSize)
        val newSetup = payload.copyOfRange(commentSize, payload.size)
        assertEquals(byteArrayOf(3).first(), newComment[0])
        assertEquals("vorbis", String(newComment, 1, 6, StandardCharsets.ISO_8859_1))
        assertEquals(1, newComment.last().toInt() and 0xFF)
        val (vendor, comments) = parseVorbis(newComment.copyOfRange(7, newComment.size - 1))
        assertEquals("Vendor Vorbis", vendor)
        assertTrue("TITLE=Novo Vorbis" in comments)
        assertTrue("ARTIST=Novo Artista" in comments)
        assertTrue("LYRICS=letra vorbis" in comments)
        assertArrayEquals(setup, newSetup)
        val newAudio = pages[2]
        assertEquals(2, testLe32(newAudio, 18))
        assertArrayEquals(audio, oggPayload(newAudio))
        input.delete()
        output.delete()
    }

    @Test
    fun opusCommentSpanningPagesUsesContinuationAndRenumbersAudio() {
        val serial = 0x77AA55
        val opusHead = bytes(ascii("OpusHead"), ByteArray(11) { it.toByte() })
        val oldTags = bytes(ascii("OpusTags"), vorbisComment("V", listOf("TITLE=Old")))
        val page0 = makeOggPage(0x02, 0, serial, 0, listOf(opusHead.size), opusHead)
        val page1 = makeOggPage(0, 0, serial, 1, listOf(oldTags.size), oldTags)
        val audio = byteArrayOf(0x78, 9, 8, 7)
        val audioPage = makeOggPage(0x04, 48_000, serial, 2, listOf(audio.size), audio)
        val input = tempFile("in-big.opus")
        val output = tempFile("out-big.opus")
        input.writeBytes(bytes(page0, page1, audioPage))

        val hugeTitle = "A".repeat(70_000)
        MetadataWriter.write(input, output, MetadataFields(hugeTitle, "Artista", "", 0), "opus")

        val pages = splitOggPages(output.readBytes())
        assertTrue(pages.size >= 4)
        assertEquals(0, pages[1][5].toInt() and 0x01)
        assertEquals(1, pages[2][5].toInt() and 0x01) // continuação do comentário na página seguinte
        val audioOut = pages.last()
        assertEquals(0x04, audioOut[5].toInt() and 0xFF)
        assertEquals(1 + pages.size - 2, testLe32(audioOut, 18))
        assertArrayEquals(audio, oggPayload(audioOut))
        input.delete()
        output.delete()
    }

    @Test
    fun unsupportedFormatGivesClearError() {
        val input = tempFile("in.wav")
        val output = tempFile("out.wav")
        input.writeBytes(ascii("RIFF\u0000\u0000\u0000\u0000WAVEfmt "))
        val error = runCatching {
            MetadataWriter.write(input, output, MetadataFields("X"), "wav")
        }.exceptionOrNull()
        assertTrue(error is MetadataWriteException)
        assertTrue(error!!.message!!.contains("MP3"))
        input.delete()
        output.delete()
    }
}
