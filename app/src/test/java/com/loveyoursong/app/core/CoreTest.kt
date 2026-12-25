package com.loveyoursong.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {

    @Test
    fun timeFormatting() {
        assertEquals("0:00", formatTime(0))
        assertEquals("1:05", formatTime(65_999))
        assertEquals("1:00:05", formatTime(3_605_000, showHours = true))
        assertEquals("5:00", formatTime(300_000, showHours = true))
        assertEquals("48 min", formatTotalTime(48 * 60_000L + 30_000))
        assertEquals("3 h 12 min", formatTotalTime((3 * 60 + 12) * 60_000L))
        assertEquals("2 h", formatTotalTime(2 * 3_600_000L))
        assertEquals("45 s", formatTotalTime(45_000))
    }

    @Test
    fun normalizeAndNaturalSort() {
        assertEquals("coracao", normalizeText("  Coração  "))
        assertEquals("sao paulo", normalizeText("São   Paulo"))
        val names = listOf("Faixa 10", "Faixa 2", "faixa 1", "Faixa 11")
        assertEquals(
            listOf("faixa 1", "Faixa 2", "Faixa 10", "Faixa 11"),
            names.sortedWith(NATURAL_ORDER)
        )
        assertTrue(isUnknownArtist(""))
        assertTrue(isUnknownArtist("Artista Desconhecido"))
        assertFalse(isUnknownArtist("Chitãozinho"))
    }

    @Test
    fun splitArtistTitleFallsBackToFileName() {
        assertEquals("Título Bonito" to "Artista Desconhecido", splitArtistTitle("Artista Desconhecido - Título Bonito"))
        assertEquals("Título" to "Artista", splitArtistTitle("01 - Artista - Título"))
        assertEquals("Só o nome" to "", splitArtistTitle("Só o nome"))
        assertEquals("Faixa" to "", splitArtistTitle("02. Faixa"))
        assertEquals("05 - " to "", splitArtistTitle("05 - "))
    }

    @Test
    fun supportedAudioExtensions() {
        assertTrue(isSupportedAudio("a.MP3"))
        assertTrue(isSupportedAudio("b.flac"))
        assertTrue(isSupportedAudio("c.m4a"))
        assertTrue(isSupportedAudio("d.MP4"))
        assertFalse(isSupportedAudio("capa.jpg"))
        assertFalse(isSupportedAudio("letra.lrc"))
    }

    @Test
    fun trackFormatLabelAndSearchBlob() {
        val track = Track(
            path = "C:/musicas/Minha Música.mp3", title = "Minha Música", artist = "Artista Teste",
            album = "Álbum Teste", durationMs = 200_000, format = "MP3", sampleRate = 44100, bitsPerSample = 0
        )
        assertEquals("MP3 · 44.1 kHz", track.formatLabel)
        assertEquals("MP3 · 48 kHz · 24 bits", track.copy(sampleRate = 48000, bitsPerSample = 24).formatLabel)
        assertTrue("minha musica" in track.searchBlob())
        assertEquals("Minha Música", track.title)
        assertTrue(PathTools.folderKey(track.path).endsWith("/musicas"))
    }

    @Test
    fun trackRoundtripJson() {
        val track = Track(path = "C:/x.mp3", title = "Oi", artist = "A", durationMs = 1234, trackNo = 2, mtime = 99)
        assertEquals(track, Track.fromJson(track.toJson()))
        val partial = Track.fromJson(org.json.JSONObject().put("path", "y.flac").put("title", "Y").put("extra", 1))
        assertEquals(Track(path = "y.flac", title = "Y"), partial)
    }

    @Test
    fun sameMusicMatchesCopiesByTagsAndDuration() {
        val base = Track(
            path = "C:/a/07. Tyr.mp3", title = "Tyr", artist = "Brothers of Metal",
            album = "Prophecy Of Ragnarok", durationMs = 215_563, size = 100
        )
        val copia = Track(
            path = "D:/b/07 - Tyr.mp3", title = "Tyr", artist = "brothers of metal",
            album = "Prophecy of Ragnarök", durationMs = 215_700, size = 200
        )
        assertTrue(sameMusic(base, copia))
        assertFalse(sameMusic(base, Track(path = "D:/b/outra.mp3", title = "Outra", artist = "Brothers of Metal", durationMs = 215_563)))
        assertFalse(sameMusic(base, Track(path = "D:/b/outra.mp3", title = "Tyr", artist = "Outra Banda", durationMs = 215_563)))
        assertFalse(sameMusic(base, Track(path = "D:/b/live.mp3", title = "Tyr", artist = "Brothers of Metal", durationMs = 240_000)))
        val semDuracao = Track(path = "D:/b/x.mp3", title = "Tyr", artist = "Brothers of Metal", album = "Prophecy Of Ragnarok")
        assertTrue(sameMusic(base, semDuracao))
        assertFalse(sameMusic(semDuracao, Track(path = "D:/b/y.mp3", title = "Tyr", artist = "Brothers of Metal", album = "Outro")))
        val outraEdicao = Track(path = "D:/c/Tyr.mp3", title = "Tyr", artist = "Brothers of Metal", album = "Outro", durationMs = 215_563)
        assertEquals(copia, findSameMusic(base, listOf(outraEdicao, copia)))
    }

    @Test
    fun safUriHelpers() {
        val tree = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
        val doc = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FRock%2F01%20-%20Faixa.mp3"
        assertEquals("01 - Faixa.mp3", PathTools.fileName(doc))
        assertEquals("01 - Faixa", PathTools.fileStem(doc))
        assertEquals("mp3", PathTools.extension(doc))
        assertEquals("Rock", PathTools.folderDisplayName(PathTools.folderKey(doc)))
        assertTrue(PathTools.isUnder(doc, tree))
        assertTrue(PathTools.isUnder(doc, "$tree/document/primary%3AMusic"))
        assertFalse(PathTools.isUnder(doc, "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FJazz"))
        assertEquals(PathTools.folderKey(doc), PathTools.folderKeyOfFolder("$tree/document/primary%3AMusic%2FRock"))
        val rootLevel = "content://com.android.externalstorage.documents/tree/primary%3A/document/primary%3Afaixa.mp3"
        assertEquals("content:com.android.externalstorage.documents/primary:", PathTools.folderKey(rootLevel))
        val child = PathTools.childUri("$tree/document/primary%3AMusic%2FRock", "01 - Faixa.mp3")
        assertEquals(doc, child)
    }

    @Test
    fun libraryFiltersAndSearch() {
        val a = Track(path = "content://auth/tree/primary%3AMusic/document/primary%3AMusic%2FRock%2Fa.mp3", title = "Coração", artist = "Artista Um", album = "Álbum")
        val b = Track(path = "content://auth/tree/primary%3AMusic/document/primary%3AMusic%2FJazz%2Fb.mp3", title = "Outra", artist = "Artista Dois", album = "Álbum")
        val tracks = listOf(a, b)
        val favs = setOf(a.key)
        val lrc = mapOf(b.key to "synced")
        val folder = "content://auth/tree/primary%3AMusic/document/primary%3AMusic%2FRock"
        assertEquals(listOf(a), filterTracks(tracks, null, FilterMode.ALL, favs, lrc, "coracao"))
        assertEquals(listOf(a, b), filterTracks(tracks, null, FilterMode.ALL, favs, lrc, "artista album"))
        assertEquals(listOf(a), filterTracks(tracks, null, FilterMode.ALL, favs, lrc, "coracao um"))
        assertEquals(listOf(a), filterTracks(tracks, null, FilterMode.FAVORITES, favs, lrc, ""))
        assertEquals(listOf(b), filterTracks(tracks, null, FilterMode.WITH_LYRICS, favs, lrc, ""))
        assertEquals(listOf(a), filterTracks(tracks, null, FilterMode.WITHOUT_LYRICS, favs, lrc, ""))
        assertEquals(listOf(a), filterTracks(tracks, folder, FilterMode.ALL, favs, lrc, ""))
    }
}
