package com.loveyoursong.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun f(vararg parts: String): File = File(tmp.root, parts.joinToString("/"))

    @Test
    fun defaultsWhenFileMissing() {
        val store = Store(f("nao", "existe.json"))
        assertEquals(emptyList<String>(), store.folders)
        assertEquals(85, store.volume)
        assertEquals("off", store.repeat)
        assertFalse(store.shuffle)
        assertFalse(store.handsFree)
        assertEquals(emptyMap<String, String>(), store.lrcMapView)
        assertEquals(emptyList<String>(), store.favoriteKeys)
        assertEquals(emptyList<Playlist>(), store.playlists)
    }

    @Test
    fun roundtripSaveAndLoad() {
        val path = f("config", "store.json")
        val store = Store(path)
        assertTrue(store.addFolder(f("musicas").path))
        assertFalse(store.addFolder(f("musicas").path))
        val audio = f("musicas", "a.mp3")
        store.setLrc(audio.path, f("letras", "a.lrc").path)
        assertTrue(store.setFavorite(audio.path, true))
        assertTrue(store.isFavorite(audio.path))
        store.setLyricsOffset(audio.path, 250)
        store.volume = 140
        store.repeat = "all"
        store.shuffle = true
        store.handsFree = true
        store.lastTrack = audio.path
        store.setScanCache(mapOf("x" to Track(path = "x", title = "A")))
        assertTrue(store.save())

        val loaded = Store(path)
        assertEquals(listOf(PathTools.normalizeKey(f("musicas").path)), loaded.folders)
        assertEquals(PathTools.normalizeKey(f("letras", "a.lrc").path), loaded.lrcFor(audio.path))
        assertTrue(loaded.isFavorite(audio.path))
        assertEquals(250, loaded.lyricsOffset(audio.path))
        assertEquals(100, loaded.volume)
        assertEquals("all", loaded.repeat)
        assertTrue(loaded.shuffle)
        assertTrue(loaded.handsFree)
        assertEquals(PathTools.normalizeKey(audio.path), loaded.lastTrack)
        assertEquals(mapOf("x" to Track(path = "x", title = "A")), loaded.scanCacheView)
    }

    @Test
    fun corruptOrWeirdFileFallsBackToDefaults() {
        val path = f("store.json")
        path.writeText("{isto não é json")
        var store = Store(path)
        assertEquals(85, store.volume)
        assertEquals(emptyList<String>(), store.folders)

        path.writeText(
            """{"volume": "alto", "repeat": "x", "folders": "nope", "favorites": [1, "a"], "lrc_map": {"k": 3}}"""
        )
        store = Store(path)
        assertEquals(85, store.volume)
        assertEquals("off", store.repeat)
        assertEquals(emptyList<String>(), store.folders)
        assertEquals(listOf("a"), store.favoriteKeys)
        assertEquals(emptyMap<String, String>(), store.lrcMapView)
    }

    @Test
    fun addFolderNestedRules() {
        val store = Store(f("s.json"))
        val parent = f("musicas")
        val child = f("musicas", "rock")
        val other = f("outras")
        listOf(parent, child, other).forEach { it.mkdirs() }
        assertTrue(store.addFolder(child.path))
        assertTrue(store.addFolder(parent.path))
        assertEquals(1, store.folders.size)
        assertEquals(PathTools.normalizeKey(parent.path), store.folders[0])
        assertFalse(store.addFolder(child.path))
        assertTrue(store.addFolder(other.path))
        assertEquals(2, store.folders.size)
        assertTrue(store.removeFolder(other.path))
        assertFalse(store.removeFolder(other.path))
        assertEquals(listOf(PathTools.normalizeKey(parent.path)), store.folders)
    }

    @Test
    fun safTreeFoldersNestedRules() {
        val store = Store(f("s.json"))
        val parent = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
        val child = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FRock"
        assertTrue(store.addFolder(child))
        assertTrue(store.addFolder(parent))
        assertEquals(listOf(parent), store.folders)
        assertFalse(store.addFolder(child))
        assertTrue(store.removeFolder(parent))
        assertTrue(store.folders.isEmpty())
    }

    @Test
    fun favoritesAndLrcRemoval() {
        val store = Store(f("s.json"))
        val audio = f("x.mp3")
        assertTrue(store.toggleFavorite(audio.path))
        assertFalse(store.toggleFavorite(audio.path))
        assertEquals(emptyList<String>(), store.favoriteKeys)
        val other = f("outro.mp3")
        store.setLrc(audio.path, f("x.lrc").path)
        store.setLyricsOffset(audio.path, -120)
        assertTrue(store.lrcFor(audio.path).isNotEmpty())
        assertEquals(-120, store.lyricsOffset(audio.path))
        store.setLrc(audio.path, f("y.lrc").path)
        assertTrue(store.lrcFor(audio.path).endsWith("y.lrc"))
        store.clearLrc(audio.path)
        assertEquals("", store.lrcFor(audio.path))
        assertEquals(0, store.lyricsOffset(audio.path))
        store.setLyricsOffset(other.path, 0)
        assertTrue(PathTools.normalizeKey(audio.path) != PathTools.normalizeKey(other.path))
        assertEquals("", store.lrcFor(other.path))
        assertFalse(store.isFavorite(other.path))
    }

    @Test
    fun setLrcNullRemovesMapping() {
        val store = Store(f("s.json"))
        val audio = f("a.mp3")
        store.setLrc(audio.path, f("a.lrc").path)
        store.setLrc(audio.path, null)
        assertEquals("", store.lrcFor(audio.path))
    }

    @Test
    fun playlistsCrudOrderAndPersistence() {
        val path = f("store.json")
        val store = Store(path)
        assertEquals(emptyList<Playlist>(), store.playlists)
        assertNull(store.createPlaylist("   "))
        val rock = store.createPlaylist("  Rock   Clássico  ")
        assertNotNull(rock)
        assertEquals("Rock Clássico", rock!!.name)
        assertEquals(emptyList<String>(), rock.tracks)
        assertNull(store.createPlaylist("rock classico"))
        val foco = store.createPlaylist("Foco")
        assertNotNull(foco)
        assertEquals(2, store.playlists.size)

        val a = f("a.mp3")
        val b = f("b.mp3")
        val c = f("c.mp3")
        val pid = rock.id
        assertTrue(store.addToPlaylist(pid, a.path))
        assertFalse(store.addToPlaylist(pid, a.path))
        assertTrue(store.addToPlaylist(pid, b.path))
        assertTrue(store.addToPlaylist(pid, c.path))
        assertEquals(
            listOf(a, b, c).map { PathTools.normalizeKey(it.path) },
            store.getPlaylist(pid)!!.tracks
        )
        assertTrue(store.movePlaylistTrack(pid, b.path, -1))
        assertEquals(
            listOf(b, a, c).map { PathTools.normalizeKey(it.path) },
            store.getPlaylist(pid)!!.tracks
        )
        assertFalse(store.movePlaylistTrack(pid, b.path, -1))
        assertFalse(store.movePlaylistTrack(pid, c.path, 1))
        assertFalse(store.movePlaylistTrack(pid, f("nao.mp3").path, 1))
        assertTrue(store.removeFromPlaylist(pid, a.path))
        assertFalse(store.removeFromPlaylist(pid, a.path))
        assertEquals(
            listOf(b, c).map { PathTools.normalizeKey(it.path) },
            store.getPlaylist(pid)!!.tracks
        )
        assertFalse(store.renamePlaylist(pid, "  "))
        assertFalse(store.renamePlaylist(pid, "Foco"))
        assertFalse(store.renamePlaylist("nao-existe", "Outra"))
        assertTrue(store.renamePlaylist(pid, "Para Viajar"))
        assertTrue(store.renamePlaylist(pid, "para viajar"))
        assertTrue(store.save())

        val loaded = Store(path)
        assertEquals(listOf("para viajar", "Foco"), loaded.playlists.map { it.name })
        assertEquals(listOf(b, c).map { PathTools.normalizeKey(it.path) }, loaded.playlists[0].tracks)
        assertTrue(loaded.deletePlaylist(pid))
        assertFalse(loaded.deletePlaylist(pid))
        assertEquals(listOf("Foco"), loaded.playlists.map { it.name })
    }

    @Test
    fun playlistsLoadSanitizesCorruptEntries() {
        val path = f("store.json")
        val audio = f("a.mp3")
        path.writeText(
            """{"playlists": [
                "lixo",
                {"id": "", "name": "Sem id", "tracks": []},
                {"id": "p1", "name": "  Boa  ", "tracks": ["${audio.path.replace("\\", "\\\\")}", "${audio.path.replace("\\", "\\\\")}", 3, ""]},
                {"id": "p1", "name": "Duplicada", "tracks": []},
                {"id": "p2", "name": "   ", "tracks": []},
                {"id": "p3", "name": "Sem trilhas", "tracks": "nope"}
            ]}"""
        )
        val store = Store(path)
        assertEquals(2, store.playlists.size)
        assertEquals("Boa", store.playlists[0].name)
        assertEquals(listOf(PathTools.normalizeKey(audio.path)), store.playlists[0].tracks)
        assertEquals(Playlist("p3", "Sem trilhas", emptyList()), store.playlists[1])
    }
}
