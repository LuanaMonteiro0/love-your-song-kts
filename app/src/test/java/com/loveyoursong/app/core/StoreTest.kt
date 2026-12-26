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
        assertEquals("title_asc", store.sortMode)
        assertEquals(1f, store.playbackSpeed, 0.0001f)
        assertFalse(store.skipSilence)
        assertEquals(-1, store.eqPreset)
        assertFalse(store.replayGain)
        assertEquals(emptyList<String>(), store.recentKeysView)
        assertEquals(emptyMap<String, Int>(), store.playCountsView)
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
    fun newAudioSettingsAndPlayHistoryRoundtrip() {
        val path = f("store.json")
        val store = Store(path)
        val a = f("a.mp3")
        val b = f("b.mp3")
        store.sortMode = "duration_desc"
        store.playbackSpeed = 1.5f
        store.skipSilence = true
        store.eqPreset = 2
        store.replayGain = true
        store.recordPlay(a.path)
        store.recordPlay(b.path)
        store.recordPlay(a.path)
        assertTrue(store.save())

        val loaded = Store(path)
        assertEquals("duration_desc", loaded.sortMode)
        assertEquals(1.5f, loaded.playbackSpeed, 0.0001f)
        assertTrue(loaded.skipSilence)
        assertEquals(2, loaded.eqPreset)
        assertTrue(loaded.replayGain)
        assertEquals(listOf(PathTools.normalizeKey(a.path), PathTools.normalizeKey(b.path)), loaded.recentKeysView)
        assertEquals(2, loaded.playCount(a.path))
        assertEquals(1, loaded.playCount(b.path))
        assertEquals(2f, Store(f("clamp.json")).apply { playbackSpeed = 9f }.playbackSpeed, 0.0001f)
        assertEquals(-1, Store(f("clamp2.json")).apply { eqPreset = -5 }.eqPreset)
        assertEquals("title_asc", Store(f("clamp3.json")).apply { sortMode = "invalido" }.sortMode)
    }

    @Test
    fun recentHistoryCapsAtEightyNewestFirst() {
        val store = Store(f("recent.json"))
        for (i in 0 until 85) store.recordPlay(f("m$i.mp3").path)
        assertEquals(80, store.recentKeysView.size)
        assertEquals(PathTools.normalizeKey(f("m84.mp3").path), store.recentKeysView.first())
        assertEquals(PathTools.normalizeKey(f("m5.mp3").path), store.recentKeysView.last())
        assertEquals(1, store.playCount(f("m0.mp3").path))
    }

    @Test
    fun backupExportAndImportRestoreDataAndPreserveScanCache() {
        val source = Store(f("origem.json"))
        val folder = f("musicas")
        source.addFolder(folder.path)
        val a = f("musicas", "a.mp3")
        source.setLrc(a.path, f("letras", "a.lrc").path)
        source.setFavorite(a.path, true)
        val playlist = source.createPlaylist("Viagem")!!
        source.addToPlaylist(playlist.id, a.path)
        source.sortMode = "artist_desc"
        source.playbackSpeed = 1.25f
        source.skipSilence = true
        source.eqPreset = 1
        source.replayGain = true
        source.recordPlay(a.path)
        source.lastTrack = a.path
        source.setScanCache(mapOf("x" to Track(path = "x", title = "A")))
        val exported = source.exportBackupJson()
        assertTrue(exported.contains("\"backup\": true"))
        assertTrue(exported.contains("Viagem"))
        assertFalse(exported.contains("scan_cache"))
        assertFalse(exported.contains("last_track"))

        val target = Store(f("destino.json"))
        target.addFolder(f("outra").path)
        target.setScanCache(mapOf("cache" to Track(path = "cache", title = "Cache")))
        assertTrue(target.importBackupJson(exported))
        assertEquals("artist_desc", target.sortMode)
        assertEquals(1.25f, target.playbackSpeed, 0.0001f)
        assertTrue(target.skipSilence)
        assertEquals(1, target.eqPreset)
        assertTrue(target.replayGain)
        assertTrue(target.isFavorite(a.path))
        assertEquals("", target.lastTrack)
        assertEquals(1, target.playCount(a.path))
        assertEquals(listOf("Viagem"), target.playlists.map { it.name })
        assertEquals(1, target.scanCacheView.size)
        assertTrue(target.scanCacheView.containsKey("cache"))
        assertEquals(1, target.folders.size)

        assertFalse(target.importBackupJson("isto não é json"))
        assertFalse(target.importBackupJson("{}"))
        assertFalse(target.importBackupJson("{\"backup\": true}"))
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
