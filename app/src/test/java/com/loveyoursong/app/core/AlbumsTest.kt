package com.loveyoursong.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AlbumsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun track(
        folder: String,
        name: String,
        title: String,
        artist: String = "Artista Teste",
        album: String = "Álbum Teste",
        trackNo: Int = 0,
        durationMs: Long = 180_000L,
    ) = Track(path = "$folder/$name", title = title, artist = artist, album = album, durationMs = durationMs, trackNo = trackNo)

    @Test
    fun groupsByAlbumOrdersTracksAndSumsDuration() {
        val folder = "${tmp.root.absolutePath}/Album A".replace('\\', '/')
        val tracks = listOf(
            track(folder, "03.mp3", "Terceira", album = "Álbum Alfa", trackNo = 3, durationMs = 100_000),
            track(folder, "01.mp3", "Primeira", album = "Álbum Alfa", trackNo = 1, durationMs = 120_000),
            track(folder, "02.mp3", "Segunda", album = "Álbum Alfa", trackNo = 2, durationMs = 140_000),
        )
        val groups = groupTracksByAlbum(tracks)
        assertEquals(1, groups.size)
        val album = groups[0]
        assertEquals("album:album alfa", album.key)
        assertEquals("Álbum Alfa", album.title)
        assertEquals("Artista Teste", album.artist)
        assertEquals(listOf("Primeira", "Segunda", "Terceira"), album.tracks.map { it.title })
        assertEquals(3, album.count)
        assertEquals(360_000L, album.totalDurationMs)
        assertEquals("Primeira", album.coverTrack.title)
    }

    @Test
    fun sortsAlbumsNaturallyAndHandlesVariousOrUnknownArtists() {
        val folder = "${tmp.root.absolutePath}/Discografia".replace('\\', '/')
        val tracks = listOf(
            track(folder, "b.mp3", "Faixa B", artist = "Artista Dois", album = "Álbum 10", trackNo = 2),
            track(folder, "a.mp3", "Faixa A", artist = "Artista Um", album = "Álbum 10", trackNo = 1),
            track(folder, "c.mp3", "Faixa C", artist = "", album = "Álbum 2", trackNo = 1),
            track(folder, "d.mp3", "Faixa D", artist = "Artista Três", album = "Álbum 2", trackNo = 2),
            track(folder, "e.mp3", "Faixa E", artist = "Artista Três", album = "Álbum 2", trackNo = 3),
        )
        val groups = groupTracksByAlbum(tracks)
        assertEquals(listOf("Álbum 2", "Álbum 10"), groups.map { it.title })
        assertEquals("Artista Três", groups[0].artist)
        assertEquals("Vários artistas", groups[1].artist)
        assertEquals(listOf("Faixa A", "Faixa B"), groups[1].tracks.map { it.title })

        val onlyUnknown = groupTracksByAlbum(listOf(track(folder, "x.mp3", "Sem Artista", artist = "", album = "Álbum X")))
        assertEquals("Artista desconhecido", onlyUnknown[0].artist)
    }

    @Test
    fun groupsMissingAlbumByFolderAndNormalizesAlbumNames() {
        val folderA = "${tmp.root.absolutePath}/Pasta A".replace('\\', '/')
        val folderB = "${tmp.root.absolutePath}/Pasta B".replace('\\', '/')
        val tracks = listOf(
            track(folderA, "01.mp3", "Sem Álbum A1", album = "", trackNo = 1),
            track(folderA, "02.mp3", "Sem Álbum A2", album = "", trackNo = 2),
            track(folderB, "01.mp3", "Sem Álbum B", album = ""),
            track(folderB, "03.mp3", "Normalizada 1", album = "Álbum Único"),
            track(folderB, "04.mp3", "Normalizada 2", album = "album unico"),
        )
        val groups = groupTracksByAlbum(tracks)
        val byTitle = groups.associateBy { it.title }
        assertTrue(albumKey(tracks[0]).startsWith("folder:"))
        assertTrue(albumKey(tracks[2]).startsWith("folder:"))
        assertEquals(2, byTitle["Pasta A"]!!.count)
        assertEquals(1, byTitle["Pasta B"]!!.count)
        assertEquals("Sem Álbum A1", byTitle["Pasta A"]!!.tracks[0].title)
        assertEquals(2, byTitle["Álbum Único"]!!.count)
        assertEquals(listOf("Normalizada 1", "Normalizada 2"), byTitle["Álbum Único"]!!.tracks.map { it.title })
    }

    @Test
    fun safUrisGroupByFolderWhenAlbumTagMissing() {
        val a = Track(
            path = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FRock%2F01.mp3",
            title = "Um", trackNo = 1,
        )
        val b = Track(
            path = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FRock%2F02.mp3",
            title = "Dois", trackNo = 2,
        )
        val other = Track(
            path = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FJazz%2F01.mp3",
            title = "Três", trackNo = 1,
        )
        val groups = groupTracksByAlbum(listOf(a, b, other))
        assertEquals(2, groups.size)
        val rock = groups.first { it.count == 2 }
        assertEquals("Rock", rock.title)
        assertEquals("Rock", PathTools.fileName(rock.coverTrack.folder))
        assertTrue(albumKey(a).startsWith("folder:content:"))
    }
}
