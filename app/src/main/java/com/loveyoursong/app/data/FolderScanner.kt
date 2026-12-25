package com.loveyoursong.app.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.loveyoursong.app.core.FOLDER_COVER_EXTENSIONS
import com.loveyoursong.app.core.FOLDER_COVER_NAMES
import com.loveyoursong.app.core.PathTools
import com.loveyoursong.app.core.Track
import com.loveyoursong.app.core.compareNatural
import com.loveyoursong.app.core.isSupportedAudio
import com.loveyoursong.app.core.splitArtistTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Varre as pastas cadastradas (URIs de árvore do SAF ou caminhos comuns), lê as
 * etiquetas com até 2 leitores em paralelo, reaproveita o cache por tamanho+data
 * de modificação e descobre letras `.lrc` e capas de pasta ao lado dos arquivos.
 */
class FolderScanner(private val context: Context) {

    private val metadataReader = MetadataReader(context)
    private val lyricsRepository = LyricsRepository(context)

    data class Sidecar(val uri: String, val state: String)

    data class Result(
        val tracks: List<Track>,
        val cache: Map<String, Track>,
        val sidecars: Map<String, Sidecar>,
        val folderCovers: Map<String, String>,
        val readCount: Int,
        val reusedCount: Int,
        val missingCount: Int,
    )

    private data class Found(
        val uri: String,
        val name: String,
        val size: Long,
        val mtime: Long,
        val sidecarUri: String?,
    )

    suspend fun scan(
        folders: List<String>,
        oldCache: Map<String, Track>,
        onProgress: (Int, Int) -> Unit,
        onFolderError: (String, String) -> Unit = { _, _ -> },
    ): Result = withContext(Dispatchers.IO) {
        val foundByKey = LinkedHashMap<String, Found>()
        val folderCovers = LinkedHashMap<String, String>()

        for (folder in folders) {
            try {
                if (PathTools.isContentUri(folder)) {
                    val treeUri = Uri.parse(folder)
                    DocumentsContract.getTreeDocumentId(treeUri) // valida a URI de árvore
                    val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                    walkTree(treeUri, rootDocId, foundByKey, folderCovers, HashSet())
                } else {
                    scanFileTree(File(folder), foundByKey, folderCovers, HashSet())
                }
            } catch (e: Exception) {
                onFolderError(folder, e.message ?: e.toString())
            }
        }

        val total = foundByKey.size
        onProgress(0, total)

        // Estado de cada letra lateral é lido uma única vez por arquivo .lrc.
        val sidecarStates = HashMap<String, String>()
        for (found in foundByKey.values) {
            val uri = found.sidecarUri ?: continue
            if (uri !in sidecarStates) sidecarStates[uri] = lyricsRepository.kindOf(uri)
        }

        val cache = LinkedHashMap<String, Track>()
        val pending = ArrayList<Pair<String, Found>>()
        val reused = ArrayList<Pair<String, Track>>()
        for ((key, found) in foundByKey) {
            val cached = oldCache[key]
            if (cached != null &&
                found.size > 0 && cached.size == found.size &&
                found.mtime > 0 && cached.mtime == found.mtime &&
                cached.title.isNotBlank()
            ) {
                val reusedTrack = cached.copy(path = found.uri)
                cache[key] = reusedTrack
                reused.add(key to reusedTrack)
            } else {
                pending.add(key to found)
            }
        }

        val done = AtomicInteger(reused.size)
        onProgress(done.get(), total)

        val semaphore = Semaphore(2)
        val readTracks = coroutineScope {
            pending.map { (key, found) ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val track = try {
                            metadataReader.read(found.uri, found.name, found.size, found.mtime)
                        } catch (_: Exception) {
                            Track(
                                path = found.uri,
                                title = splitArtistTitle(PathTools.fileStem(found.name)).first,
                                size = found.size,
                                mtime = found.mtime,
                            )
                        }
                        onProgress(done.incrementAndGet(), total)
                        key to track
                    }
                }
            }.awaitAll()
        }
        for ((key, track) in readTracks) cache[key] = track

        val sidecarByKey = HashMap<String, Sidecar>()
        for ((key, found) in foundByKey) {
            val uri = found.sidecarUri ?: continue
            val state = sidecarStates[uri] ?: "none"
            if (state != "none") sidecarByKey[key] = Sidecar(uri, state)
        }

        val tracks = cache.values.sortedWith(Comparator { a, b ->
            compareNatural(
                a.title.ifBlank { PathTools.fileStem(a.path) },
                b.title.ifBlank { PathTools.fileStem(b.path) },
            )
        })

        onProgress(total, total)
        Result(
            tracks = tracks,
            cache = cache,
            sidecars = sidecarByKey,
            folderCovers = folderCovers,
            readCount = readTracks.size,
            reusedCount = reused.size,
            missingCount = 0,
        )
    }

    // -- SAF (DocumentsContract) ----------------------------------------------

    private data class Child(
        val docId: String,
        val name: String,
        val mime: String,
        val size: Long,
        val mtime: Long,
        val uri: String,
    )

    private fun queryChildren(treeUri: Uri, parentDocId: String): List<Child> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val result = ArrayList<Child>()
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            val mtimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            if (idIdx < 0 || nameIdx < 0) return@use
            while (cursor.moveToNext()) {
                val docId = cursor.getString(idIdx) ?: continue
                val name = cursor.getString(nameIdx) ?: continue
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "" else ""
                val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                val mtime = if (mtimeIdx >= 0 && !cursor.isNull(mtimeIdx)) cursor.getLong(mtimeIdx) else 0L
                val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString()
                result.add(Child(docId, name, mime, size, mtime, childUri))
            }
        }
        return result
    }

    private fun walkTree(
        treeUri: Uri,
        parentDocId: String,
        found: MutableMap<String, Found>,
        folderCovers: MutableMap<String, String>,
        visited: MutableSet<String>,
    ) {
        if (!visited.add(parentDocId)) return
        val children = try {
            queryChildren(treeUri, parentDocId)
        } catch (_: Exception) {
            return
        }

        val childComparator = Comparator<Child> { a, b -> compareNatural(a.name, b.name) }
        val dirs = children.filter { it.mime == DocumentsContract.Document.MIME_TYPE_DIR && !it.name.startsWith(".") }
            .sortedWith(childComparator)
        val files = children.filter { it.mime != DocumentsContract.Document.MIME_TYPE_DIR }

        // Capa da pasta: cover/folder/front/album/capa × jpg/jpeg/png/webp (sem diferenciar caixa).
        val coverIndex = HashMap<String, String>()
        for (file in files) coverIndex.putIfAbsent(file.name.lowercase(), file.uri)
        val folderKey = "content:${treeUri.authority}/$parentDocId"
        for (base in FOLDER_COVER_NAMES) {
            var chosen: String? = null
            for (ext in FOLDER_COVER_EXTENSIONS) {
                chosen = coverIndex["$base$ext"]
                if (chosen != null) break
            }
            if (chosen != null) {
                folderCovers[folderKey] = chosen
                break
            }
        }

        val lrcIndex = HashMap<String, String>()
        for (file in files) {
            val lower = file.name.lowercase()
            if (lower.endsWith(".lrc")) lrcIndex.putIfAbsent(lower, file.uri)
        }

        for (child in files.filter { isSupportedAudio(it.name) }.sortedWith(childComparator)) {
            val dot = child.name.lastIndexOf('.')
            val stem = (if (dot > 0) child.name.substring(0, dot) else child.name).lowercase()
            val sidecarUri = lrcIndex["$stem.lrc"]
            val key = PathTools.normalizeKey(child.uri)
            if (key !in found) {
                found[key] = Found(child.uri, child.name, child.size, child.mtime, sidecarUri)
            }
        }

        for (dir in dirs) {
            walkTree(treeUri, dir.docId, found, folderCovers, visited)
        }
    }

    // -- Caminhos comuns (fallback / testes) ----------------------------------

    private fun scanFileTree(
        root: File,
        found: MutableMap<String, Found>,
        folderCovers: MutableMap<String, String>,
        visited: MutableSet<String>,
    ) {
        if (!root.isDirectory) return
        val canonical = try {
            root.canonicalPath
        } catch (_: Exception) {
            root.absolutePath
        }
        if (!visited.add(canonical)) return

        val children = root.listFiles() ?: return
        val childComparator = Comparator<File> { a, b -> compareNatural(a.name, b.name) }
        val dirs = children.filter { it.isDirectory && !it.name.startsWith(".") }.sortedWith(childComparator)
        val files = children.filter { it.isFile }

        val folderKey = PathTools.folderKeyOfFolder(PathTools.normalizeFsPath(root.absolutePath))
        for (base in FOLDER_COVER_NAMES) {
            var chosen: String? = null
            for (ext in FOLDER_COVER_EXTENSIONS) {
                val match = files.firstOrNull { it.name.equals("$base$ext", ignoreCase = true) }
                if (match != null) {
                    chosen = PathTools.normalizeFsPath(match.absolutePath)
                    break
                }
            }
            if (chosen != null) {
                folderCovers[folderKey] = chosen
                break
            }
        }

        val lrcIndex = HashMap<String, String>()
        for (file in files) {
            val lower = file.name.lowercase()
            if (lower.endsWith(".lrc")) lrcIndex.putIfAbsent(lower, PathTools.normalizeFsPath(file.absolutePath))
        }

        for (file in files.filter { isSupportedAudio(it.name) }.sortedWith(childComparator)) {
            val dot = file.name.lastIndexOf('.')
            val stem = (if (dot > 0) file.name.substring(0, dot) else file.name).lowercase()
            val path = PathTools.normalizeFsPath(file.absolutePath)
            val key = PathTools.normalizeKey(path)
            if (key !in found) {
                found[key] = Found(path, file.name, file.length(), file.lastModified(), lrcIndex["$stem.lrc"])
            }
        }

        for (dir in dirs) scanFileTree(dir, found, folderCovers, visited)
    }
}
