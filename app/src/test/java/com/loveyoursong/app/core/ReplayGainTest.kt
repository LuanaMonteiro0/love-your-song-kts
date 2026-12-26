package com.loveyoursong.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class ReplayGainTest {

    @Test
    fun parsesTrackGainWithPriorityOverAlbum() {
        val text = "TXXX\u0000REPLAYGAIN_TRACK_GAIN\u0000-6.50 dB\nTXXX\u0000REPLAYGAIN_ALBUM_GAIN\u0000-8.00 dB"
        val data = text.toByteArray(StandardCharsets.ISO_8859_1)
        assertEquals(-6.5f, ReplayGainTag.trackGain(data)!!, 0.001f)
        assertEquals(-8f, ReplayGainTag.albumGain(data)!!, 0.001f)
        assertEquals(-6.5f, ReplayGainTag.parse(data)!!, 0.001f)
    }

    @Test
    fun parsesAlbumOnlyAndCommaDecimal() {
        val data = "REPLAYGAIN_ALBUM_GAIN=-4,25 dB".toByteArray(StandardCharsets.ISO_8859_1)
        assertNull(ReplayGainTag.trackGain(data))
        assertEquals(-4.25f, ReplayGainTag.parse(data)!!, 0.001f)
    }

    @Test
    fun parsesUtf16LittleEndianTags() {
        val data = "junk REPLAYGAIN_TRACK_GAIN: +1.20 dB".toByteArray(StandardCharsets.UTF_16LE)
        assertEquals(1.2f, ReplayGainTag.parse(data)!!, 0.001f)
    }

    @Test
    fun ignoresMissingOrOutOfRangeValues() {
        assertNull(ReplayGainTag.parse(ByteArray(0)))
        assertNull(ReplayGainTag.parse("sem etiqueta".toByteArray()))
        assertNull(ReplayGainTag.parse("REPLAYGAIN_TRACK_GAIN=+99 dB".toByteArray()))
        assertNull(ReplayGainTag.parse("REPLAYGAIN_TRACK_GAIN=abc dB".toByteArray()))
    }

    @Test
    fun factorOnlyAttenuatesAndClamps() {
        assertEquals(1f, replayGainFactor(null), 0.0001f)
        assertEquals(1f, replayGainFactor(0f), 0.0001f)
        assertEquals(1f, replayGainFactor(4.5f), 0.0001f)
        assertEquals(0.5012f, replayGainFactor(-6f), 0.002f)
        assertEquals(0.05f, replayGainFactor(-120f), 0.0001f)
        assertTrue(replayGainFactor(-3f) < 1f)
    }
}
