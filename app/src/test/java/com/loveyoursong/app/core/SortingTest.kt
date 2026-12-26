package com.loveyoursong.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SortingTest {

    private fun track(
        name: String,
        title: String = name,
        artist: String = "",
        album: String = "",
        duration: Long = 0L,
        mtime: Long = 0L,
    ) = Track(
        path = "C:/musicas/$name.mp3",
        title = title,
        artist = artist,
        album = album,
        durationMs = duration,
        mtime = mtime,
    )

    private val list = listOf(
        track("1", title = "Bravo", artist = "Zeta", album = "Beta", duration = 200, mtime = 10),
        track("2", title = "alfa", artist = "alfa", album = "Alfa", duration = 350, mtime = 30),
        track("3", title = "Charlie", artist = "Beta", album = "", duration = 120, mtime = 20),
    )

    private fun titles(mode: SortMode) = sortTracks(list, mode).map { it.title }

    @Test
    fun titleOrdersIgnoreCaseAndRespectDirection() {
        assertEquals(listOf("alfa", "Bravo", "Charlie"), titles(SortMode.TITLE_ASC))
        assertEquals(listOf("Charlie", "Bravo", "alfa"), titles(SortMode.TITLE_DESC))
    }

    @Test
    fun artistAndAlbumOrders() {
        assertEquals(listOf("alfa", "Charlie", "Bravo"), titles(SortMode.ARTIST_ASC))
        assertEquals(listOf("Bravo", "Charlie", "alfa"), titles(SortMode.ARTIST_DESC))
        assertEquals(listOf("alfa", "Bravo", "Charlie"), titles(SortMode.ALBUM_ASC))
        assertEquals(listOf("Charlie", "Bravo", "alfa"), titles(SortMode.ALBUM_DESC))
    }

    @Test
    fun durationAndRecentOrders() {
        assertEquals(listOf("Charlie", "Bravo", "alfa"), titles(SortMode.DURATION_ASC))
        assertEquals(listOf("alfa", "Bravo", "Charlie"), titles(SortMode.DURATION_DESC))
        assertEquals(listOf("alfa", "Charlie", "Bravo"), titles(SortMode.RECENT))
    }

    @Test
    fun fallbackTitleUsesFileNameAndFromKeyFallsBackToDefault() {
        val unnamed = track("sem-titulo", title = "", artist = "A")
        assertEquals("sem-titulo", sortTracks(listOf(unnamed) + list, SortMode.TITLE_ASC).last().stem)
        assertEquals(SortMode.TITLE_ASC, SortMode.fromKey("desconhecido"))
        assertEquals(SortMode.DURATION_DESC, SortMode.fromKey("duration_desc"))
        assertEquals(SortMode.DEFAULT, SortMode.fromKey(null))
    }
}
