package com.loveyoursong.app.core

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Caminhos no Android: pastas escolhidas pelo SAF viram URIs `content://...`
 * (document tree), enquanto arquivos abertos por "Abrir com" podem ser URIs
 * ou caminhos comuns. Estas funções dão uma identidade estável para os dois
 * casos, sem depender de APIs do Android (assim o núcleo continua testável na JVM).
 */
object PathTools {

    fun isContentUri(path: String): Boolean = path.startsWith("content://", ignoreCase = true)

    /** Decodifica %XX (UTF-8) sem transformar '+' em espaço. */
    fun percentDecode(text: String): String {
        if ('%' !in text) return text
        val out = ByteArrayOutputStream(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '%' && i + 2 < text.length) {
                val hi = Character.digit(text[i + 1], 16)
                val lo = Character.digit(text[i + 2], 16)
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            val bytes = c.toString().toByteArray(StandardCharsets.UTF_8)
            out.write(bytes, 0, bytes.size)
            i++
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }

    /** Caminho de arquivo comum normalizado (separador '/', sem '.'/'..' nem barras duplicadas). */
    fun normalizeFsPath(path: String): String {
        var p = path.trim().replace('\\', '/')
        if (p.isEmpty()) return p
        val prefix: String
        val rest: String
        when {
            p.startsWith("//") -> {
                prefix = "//"
                rest = p.substring(2)
            }
            p.startsWith("/") -> {
                prefix = "/"
                rest = p.substring(1)
            }
            p.length >= 2 && p[1] == ':' && p[0].isLetter() -> {
                prefix = p.substring(0, 2)
                rest = p.substring(2)
            }
            else -> {
                prefix = ""
                rest = p
            }
        }
        val parts = ArrayList<String>()
        for (segment in rest.split('/')) {
            if (segment.isEmpty() || segment == ".") continue
            if (segment == "..") {
                if (parts.isNotEmpty() && parts.last() != "..") parts.removeAt(parts.size - 1)
                else if (prefix.isEmpty()) parts.add("..")
                continue
            }
            parts.add(segment)
        }
        val body = parts.joinToString("/")
        return when {
            prefix == "/" -> "/$body"
            prefix == "//" -> "//$body"
            prefix.length == 2 -> prefix + "/" + body
            else -> body.ifEmpty { "." }
        }
    }

    /** Chave estável para comparar caminhos/URIs. */
    fun normalizeKey(path: String): String {
        val p = path.trim()
        if (isContentUri(p)) return p.trimEnd('/')
        return normalizeFsPath(p)
    }

    /** Normaliza um caminho para guardar no armazenamento. */
    fun absolutePath(path: String): String {
        val p = path.trim()
        if (p.isEmpty()) return ""
        if (isContentUri(p)) return normalizeKey(p)
        return normalizeFsPath(p)
    }

    private data class UriParts(val authority: String, val treeId: String?, val docId: String?)

    /**
     * Extrai autoridade, árvore e document id (decodificados) de uma URI do SAF
     * (`content://auth/tree/<arvore>/document/<doc>` ou `content://auth/document/<doc>`).
     */
    private fun parseDocumentUri(uri: String): UriParts? {
        val withoutScheme = uri.substringAfter("://", "")
        if (withoutScheme.isEmpty()) return null
        val slash = withoutScheme.indexOf('/')
        if (slash <= 0) return null
        val authority = withoutScheme.substring(0, slash)
        val segments = withoutScheme.substring(slash + 1).substringBefore('?').split('/')
        var docId: String? = null
        var treeId: String? = null
        var i = 0
        while (i < segments.size) {
            when (segments[i]) {
                "document" -> if (i + 1 < segments.size) docId = percentDecode(segments[i + 1])
                "tree" -> if (i + 1 < segments.size) treeId = percentDecode(segments[i + 1])
            }
            i++
        }
        if (docId == null && treeId == null) return null
        return UriParts(authority, treeId, docId)
    }

    /** Document id "cru" (decodificado) de uma URI, ou null se não for URI de documento. */
    fun documentId(path: String): String? = if (isContentUri(path)) parseDocumentUri(path)?.docId ?: parseDocumentUri(path)?.treeId else null

    fun uriAuthority(path: String): String? = if (isContentUri(path)) parseDocumentUri(path)?.authority else null

    /** Nome do arquivo/pasta (para URIs, o último trecho do document id). */
    fun fileName(path: String): String {
        if (isContentUri(path)) {
            val doc = documentId(path) ?: return percentDecode(path.substringAfterLast('/'))
            return doc.trimEnd('/').substringAfterLast('/')
        }
        val norm = normalizeFsPath(path)
        if (norm.isEmpty()) return ""
        return norm.trimEnd('/').substringAfterLast('/')
    }

    fun extension(path: String): String {
        val name = fileName(path)
        val dot = name.lastIndexOf('.')
        return if (dot > 0 && dot < name.length - 1) name.substring(dot + 1).lowercase() else ""
    }

    fun fileStem(path: String): String {
        val name = fileName(path)
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }

    /** Document id da pasta (para URIs de árvore ou de documento de pasta). */
    private fun folderDocId(folderUri: String): String? {
        val parts = parseDocumentUri(folderUri) ?: return null
        return (parts.docId ?: parts.treeId)?.trimEnd('/')
    }

    /**
     * Chave de pasta de uma pasta cadastrada/URI de árvore: "content:<autoridade>/<docId>".
     * Para caminhos comuns, o próprio caminho normalizado.
     */
    fun folderKeyOfFolder(folder: String): String {
        if (!isContentUri(folder)) return normalizeFsPath(folder)
        val parts = parseDocumentUri(folder) ?: return normalizeKey(folder)
        val doc = (parts.docId ?: parts.treeId ?: return normalizeKey(folder)).trimEnd('/')
        return "content:${parts.authority}/$doc"
    }

    /**
     * Chave da pasta que contém um arquivo (identidade estável, usada como chave de
     * agrupamento e de filtro por pasta). Para URIs: "content:<autoridade>/<docId da pasta>".
     * Para caminhos comuns: o caminho normalizado da pasta.
     */
    fun folderKey(path: String): String {
        if (!isContentUri(path)) {
            val norm = normalizeFsPath(path)
            val slash = norm.lastIndexOf('/')
            return when {
                slash < 0 -> "."
                slash == 0 -> "/"
                slash == 2 && norm.length > 2 && norm[1] == ':' -> norm.substring(0, 3) // "C:/"
                else -> norm.substring(0, slash)
            }
        }
        val parts = parseDocumentUri(path) ?: return normalizeKey(path)
        val doc = (parts.docId ?: parts.treeId ?: return normalizeKey(path)).trimEnd('/')
        val cut = doc.lastIndexOf('/')
        val parentDoc = if (cut >= 0) doc.substring(0, cut) else doc.substringBefore(':') + ":"
        return "content:${parts.authority}/$parentDoc"
    }

    /** Nome visível de uma pasta a partir da chave de pasta (ou caminho). */
    fun folderDisplayName(folderKeyOrPath: String): String {
        val name = if (folderKeyOrPath.startsWith("content:")) {
            val doc = folderKeyOrPath.substringAfter('/', folderKeyOrPath)
            val last = doc.trimEnd('/').substringAfterLast('/')
            last.ifEmpty { doc.trimEnd('/') }
        } else {
            val norm = normalizeFsPath(folderKeyOrPath)
            val last = norm.trimEnd('/').substringAfterLast('/')
            last.ifEmpty { norm }
        }
        // Raiz de um volume do SAF ("primary:", "1A2B-3C4D:") não tem nome de pasta.
        if (name.endsWith(":")) {
            val prefix = name.dropLast(1)
            if (prefix.isEmpty()) return "Armazenamento"
            return when (prefix.lowercase()) {
                "primary" -> "Armazenamento interno"
                "home" -> "Documentos"
                else -> "Cartão SD"
            }
        }
        return name
    }

    private fun contains(parentKey: String, childKey: String): Boolean {
        if (parentKey == childKey) return true
        val prefix = if (parentKey.endsWith(":") || parentKey.endsWith("/")) parentKey else "$parentKey/"
        return childKey.startsWith(prefix)
    }

    /** A faixa/arquivo (ou subpasta) está dentro da pasta informada? */
    fun isUnder(path: String, folder: String): Boolean {
        val parentKey = folderKeyOfFolder(folder)
        val childKey = if (isContentUri(path)) folderKey(path) else normalizeFsPath(path)
        return contains(parentKey, childKey)
    }

    /** Uma chave de pasta está contida em outra? */
    fun folderContains(outerKey: String, innerKey: String): Boolean = contains(outerKey, innerKey)

    /** Monta a URI de um filho (arquivo/pasta) a partir da URI de árvore de uma pasta do SAF. */
    fun childUri(folderUri: String, name: String): String? {
        if (!isContentUri(folderUri)) {
            val base = normalizeFsPath(folderUri).trimEnd('/')
            return "$base/$name"
        }
        val parts = parseDocumentUri(folderUri) ?: return null
        val parentDoc = (parts.docId ?: parts.treeId ?: return null).trimEnd('/')
        val encodedParent = encodeDocId(parentDoc)
        val treeDoc = parts.treeId ?: parentDoc
        val encodedChild = encodeDocId("$parentDoc/$name")
        return "content://${parts.authority}/tree/${encodeDocId(treeDoc)}/document/$encodedChild"
    }

    fun encodeDocId(docId: String): String = buildString {
        for (byte in docId.toByteArray(StandardCharsets.UTF_8)) {
            val c = byte.toInt() and 0xFF
            val ch = c.toChar()
            if (c in 0x30..0x39 || c in 0x41..0x5A || c in 0x61..0x7A || ch in "._-~") append(ch)
            else append('%').append("%02X".format(c))
        }
    }
}
