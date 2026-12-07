package org.shppointcap.app.map

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile

/**
 * Byte-level access to a shapefile folder (the app's `<dataFolder>/GPS_MAP/`
 * via SAF, or any plain directory). Reading is by .shp/.shx/.dbf name; the
 * editable (point) layer is rewritten in full on "Save Edits".
 */
interface MapFileDir {
    fun listFiles(): List<String>            /** all file names in the folder */
    fun readFile(name: String): ByteArray?
    /** First [maxBytes] of a file (shapefile header, .prj) — a full readFile of
     *  a multi-MB layer just to read its 100-byte header is the main lag source. */
    fun readHeader(name: String, maxBytes: Int): ByteArray?
    fun overwriteFile(name: String, bytes: ByteArray): Boolean
    /** Create a new file (used for the first save of the POINTS layer). */
    fun createFile(name: String, bytes: ByteArray): Boolean
    /** Rename a file within the folder (case normalization / conflict guard). */
    fun renameFile(oldName: String, newName: String): Boolean
    /** Drop cached listing + bytes (Close_MAP frees tens of MB on small phones). */
    fun clearCaches()

    /** Size of a file in bytes without reading it, or -1 when unknown. */
    fun fileSize(name: String): Long = -1L

    /** Forget any cached bytes of one file (memory-sensitive loops call this after each file). */
    fun dropCached(name: String) {}

    /** A fresh stream over a file (never the byte cache); the caller closes it. */
    fun openRead(name: String): java.io.InputStream? = readFile(name)?.inputStream()

    /** Random access to a file in place (a large raster), or null; the caller closes it. */
    fun openReadDescriptor(name: String): android.os.ParcelFileDescriptor? = null

    /**
     * Create or replace [name] by copying [input] in small chunks, so a large
     * layer never has to fit in memory. [onBytes] gets the running byte count.
     * The default falls back to the whole-file path for simple implementations.
     */
    fun copyIn(name: String, input: java.io.InputStream, onBytes: (Long) -> Unit = {}): Boolean =
        createFile(name, input.readBytes())
}

class SafMapDir(private val context: Context, private val treeUri: Uri) : MapFileDir {

    private val resolver = context.applicationContext.contentResolver

    private val root: DocumentFile?
        get() = try {
            DocumentFile.fromTreeUri(context.applicationContext, treeUri)
        } catch (e: Exception) { null }

    /**
     * Folder holding the shapefiles, resolved once per instance:
     * `<tree>/GPS_MAP` when it exists; a tree that already contains `*.shp`
     * files directly (the flat layout users create by copying SHP_CAP into
     * Documents) is used as-is; otherwise there is no layer folder yet and
     * [createFile] makes `GPS_MAP` on the first save.
     */
    private var layerFolder: DocumentFile? = null
    private var layerResolved = false
    /** Cached listing of [layerFolder] — DocumentFile.findFile() is a full
     *  directory query per call, so every readFile/overwrite would re-list. */
    private var folderChildren: Map<String, DocumentFile>? = null
    /**
     * Raw file bytes by name. Viewport reloads re-read every layer; on slow
     * storage that is minutes per pan/zoom. Cleared for a file on write, and
     * wholesale on folder switch (new instance). External mid-session copies
     * need a map restart to appear.
     */
    private val bytesCache = BytesCache(64L * 1024 * 1024)

    fun mapFolder(): DocumentFile? {
        if (layerResolved) return layerFolder
        layerResolved = true
        layerFolder = try {
            val r = root ?: return null
            val top = SafListing.children(context, r)
            top["GPS_MAP"]?.takeIf { it.isDirectory }
                ?: r.takeIf { top.keys.any { it.endsWith(".shp", true) } }
                    ?.also { folderChildren = top }
        } catch (e: Exception) { null }
        return layerFolder
    }

    /** A file in the layer folder. Refreshes the cached listing on a miss so
     *  externally added files (USB copy) and empty-first-listing hiccups heal
     *  instead of failing every read while listFiles() still shows files. */
    private fun child(name: String): DocumentFile? = try {
        folderChildren?.get(name) ?: refreshChildren().get(name)
    } catch (e: Exception) { null }

    private fun refreshChildren(): Map<String, DocumentFile> {
        val map = try {
            mapFolder()?.let { SafListing.children(context, it) }
        } catch (e: Exception) { null }.orEmpty()
        folderChildren = map
        return map
    }

    override fun clearCaches() {
        folderChildren = null
        bytesCache.clear()
    }

    /**
     * Served from [folderChildren] (one provider query per session, not per
     * call). A save writes .shp/.shx/.dbf + up to 4 aux files, and every
     * writeMapFile() used to re-list the folder — 7 full SAF directory
     * queries per save, ~25 s on a slow phone. [createFile] invalidates the
     * cache; [clearCaches] drops it.
     */
    override fun listFiles(): List<String> = try {
        (folderChildren ?: refreshChildren()).keys.sorted()
    } catch (e: Exception) { emptyList() }

    override fun readFile(name: String): ByteArray? = try {
        bytesCache.get(name) ?: child(name)?.let { f ->
            resolver.openInputStream(f.uri)?.use { it.readBytes() }
        }?.also { bytesCache.put(name, it) }
    } catch (e: Exception) { null }

    override fun readHeader(name: String, maxBytes: Int): ByteArray? = try {
        child(name)?.let { f ->
            resolver.openInputStream(f.uri)?.use { input ->
                val buf = ByteArray(maxBytes)
                var off = 0
                var zeroes = 0
                // Some providers spuriously return 0 (readBytes() retries, so a
                // break-on-zero here fails files that full reads handle fine).
                while (off < maxBytes && zeroes < 100) {
                    val n = input.read(buf, off, maxBytes - off)
                    if (n < 0) break
                    if (n == 0) { zeroes++; continue }
                    off += n
                }
                if (off > 0) return@let buf.copyOf(off)
                // Partial path failed: fall back to a full read (proven path).
                readFile(name)?.let { full ->
                    if (full.isEmpty()) null else full.copyOf(minOf(maxBytes, full.size))
                }
            }
        }
    } catch (e: Exception) { null }

    override fun overwriteFile(name: String, bytes: ByteArray): Boolean {
        bytesCache.remove(name)
        val f = child(name) ?: return false
        val folder = mapFolder() ?: return false
        // Best-effort atomic write: write to a temp document, validate by
        // re-read, then rename to the target name. SAF rename is
        // provider-dependent, so fall back to a direct overwrite + re-read
        // validation when rename is unsupported. Temp files are cleaned up.
        try {
            val tempName = "$name.tmp"
            child(tempName)?.delete()
            val temp = folder.createFile("application/octet-stream", tempName)
            if (temp != null) {
                val wrote = resolver.openOutputStream(temp.uri, "wt")?.use { it.write(bytes); true } ?: false
                if (wrote) {
                    val readBack = resolver.openInputStream(temp.uri)?.use { it.readBytes() }
                    if (readBack != null && readBack.contentEquals(bytes)) {
                        var renamed = false
                        try { renamed = temp.renameTo(name) } catch (e: Exception) { renamed = false }
                        if (renamed) {
                            try { if (f.uri != temp.uri) f.delete() } catch (e: Exception) { }
                            folderChildren = null
                            bytesCache.remove(name)
                            try { child(tempName)?.delete() } catch (e: Exception) { }
                            return true
                        }
                    }
                }
                try { temp.delete() } catch (e: Exception) { }
            }
        } catch (e: Exception) { /* fall through to direct overwrite */ }
        // Fallback: direct overwrite + re-read validation.
        return try {
            bytesCache.remove(name)
            val directOk = resolver.openOutputStream(f.uri, "wt")?.use { it.write(bytes); true } ?: false
            if (!directOk) return false
            val readBack = resolver.openInputStream(f.uri)?.use { it.readBytes() }
            readBack != null && readBack.contentEquals(bytes)
        } catch (e: Exception) { false }
    }

    override fun createFile(name: String, bytes: ByteArray): Boolean {
        // Never creates folders: the user uploads SHP_CAP with GPS_MAP
        // (or flat .shp files) already in place. Without a layer folder
        // there is nowhere to write — caller reports it.
        val folder = mapFolder() ?: return false
        if (child(name) != null) return overwriteFile(name, bytes)
        bytesCache.remove(name)
        // Best-effort atomic write via temp + rename (name does not exist yet,
        // so rename is safe); fall back to direct create + re-read validation.
        try {
            val tempName = "$name.tmp"
            child(tempName)?.delete()
            val temp = folder.createFile("application/octet-stream", tempName)
            if (temp != null) {
                val wrote = resolver.openOutputStream(temp.uri, "wt")?.use { it.write(bytes); true } ?: false
                if (wrote) {
                    val readBack = resolver.openInputStream(temp.uri)?.use { it.readBytes() }
                    if (readBack != null && readBack.contentEquals(bytes)) {
                        var renamed = false
                        try { renamed = temp.renameTo(name) } catch (e: Exception) { renamed = false }
                        if (renamed) {
                            folderChildren = null
                            bytesCache.remove(name)
                            try { child(tempName)?.delete() } catch (e: Exception) { }
                            return true
                        }
                    }
                }
                try { temp.delete() } catch (e: Exception) { }
            }
        } catch (e: Exception) { /* fall through */ }
        // Fallback: direct create + re-read validation.
        return try {
            val f = folder.createFile("application/octet-stream", name) ?: return false
            folderChildren = null
            bytesCache.remove(name)
            val wrote = resolver.openOutputStream(f.uri, "wt")?.use { it.write(bytes); true } ?: false
            if (!wrote) return false
            val readBack = resolver.openInputStream(f.uri)?.use { it.readBytes() }
            readBack != null && readBack.contentEquals(bytes)
        } catch (e: Exception) { false }
    }

    override fun dropCached(name: String) { bytesCache.remove(name) }

    override fun fileSize(name: String): Long = try {
        child(name)?.length() ?: -1L
    } catch (e: Exception) { -1L }

    override fun openRead(name: String): java.io.InputStream? = try {
        child(name)?.let { resolver.openInputStream(it.uri) }
    } catch (e: Exception) { null }

    override fun openReadDescriptor(name: String): android.os.ParcelFileDescriptor? = try {
        child(name)?.let { resolver.openFileDescriptor(it.uri, "r") }
    } catch (e: Exception) { null }

    /**
     * Chunked create/replace. The data goes into a temporary document first and
     * is checked by size, so an interrupted copy never leaves a half-written
     * layer under the real name. A name that already exists is overwritten in
     * place from the finished temp copy (no rename needed, so no provider
     * renaming it "name (1)"); a new name is renamed into place, with a
     * stream copy as the fallback when the provider cannot rename.
     */
    override fun copyIn(name: String, input: java.io.InputStream, onBytes: (Long) -> Unit): Boolean {
        val folder = mapFolder() ?: return false
        bytesCache.remove(name)
        var temp: DocumentFile? = null
        try {
            child("$name.tmp")?.delete()
            temp = folder.createFile("application/octet-stream", "$name.tmp") ?: return false
            folderChildren = null
            val written = resolver.openOutputStream(temp.uri, "wt")?.use {
                StreamCopy.pump(input, it, onBytes)
            } ?: return false
            if (!sizeIs(temp, written)) return false
            val existing = child(name)
            val ok = if (existing != null) {
                streamInto(temp, existing, written)
            } else {
                val renamed = try { temp.renameTo(name) } catch (e: Exception) { false }
                if (renamed) {
                    temp = null
                    true
                } else {
                    val dest = folder.createFile("application/octet-stream", name)
                    dest != null && streamInto(temp, dest, written)
                }
            }
            return ok
        } catch (e: Exception) {
            return false
        } finally {
            folderChildren = null
            bytesCache.remove(name)
            try { temp?.delete() } catch (e: Exception) { }
        }
    }

    private fun sizeIs(doc: DocumentFile, expected: Long): Boolean {
        if (doc.length() == expected) return true
        // Some providers report 0 until re-queried: count what is really there.
        return resolver.openInputStream(doc.uri)?.use { StreamCopy.countBytes(it) } == expected
    }

    private fun streamInto(from: DocumentFile, to: DocumentFile, expected: Long): Boolean {
        val copied = resolver.openInputStream(from.uri)?.use { src ->
            resolver.openOutputStream(to.uri, "wt")?.use { StreamCopy.pump(src, it) }
        }
        return copied == expected && sizeIs(to, expected)
    }

    override fun renameFile(oldName: String, newName: String): Boolean {
        return try {
            val oldDoc = child(oldName) ?: return false
            // conflict guard: target already exists
            if (child(newName) != null) return false
            val ok = try { oldDoc.renameTo(newName) } catch (e: Exception) { false }
            if (ok) {
                folderChildren = null
                bytesCache.remove(oldName)
                bytesCache.remove(newName)
            }
            ok
        } catch (e: Exception) { false }
    }
}

class FileMapDir(private val dir: java.io.File) : MapFileDir {
    private val bytesCache = BytesCache(64L * 1024 * 1024)

    override fun clearCaches() {
        bytesCache.clear()
    }

    override fun listFiles(): List<String> =
        dir.listFiles()?.map { it.name }?.sorted().orEmpty()

    override fun readFile(name: String): ByteArray? =
        bytesCache.get(name)
            ?: java.io.File(dir, name).takeIf { it.exists() }?.readBytes()
                ?.also { bytesCache.put(name, it) }

    override fun readHeader(name: String, maxBytes: Int): ByteArray? =
        java.io.File(dir, name).takeIf { it.exists() }?.inputStream()?.use { input ->
            val buf = ByteArray(maxBytes)
            var off = 0
            while (off < maxBytes) {
                val n = input.read(buf, off, maxBytes - off)
                if (n <= 0) break
                off += n
            }
            if (off == 0) null else buf.copyOf(off)
        }

    override fun overwriteFile(name: String, bytes: ByteArray): Boolean {
        bytesCache.remove(name)
        if (!dir.exists()) dir.mkdirs()
        val target = java.io.File(dir, name)
        val tmp = java.io.File(dir, "$name.tmp")
        // Atomic write: write to sibling .tmp, re-read and compare, delete
        // target, then rename .tmp -> target. On rename failure fall back to
        // a direct overwrite + re-read validation. Temp file always cleaned up.
        return try {
            tmp.writeBytes(bytes)
            val readBack = tmp.readBytes()
            if (!readBack.contentEquals(bytes)) { tmp.delete(); return false }
            if (target.exists() && !target.delete()) {
                tmp.delete()
                return directOverwrite(target, bytes)
            }
            if (tmp.renameTo(target)) {
                tmp.delete()
                val finalRead = try { target.readBytes() } catch (e: Exception) { null }
                if (finalRead != null && finalRead.contentEquals(bytes)) true
                else directOverwrite(target, bytes)
            } else {
                tmp.delete()
                directOverwrite(target, bytes)
            }
        } catch (e: Exception) {
            tmp.delete()
            directOverwrite(target, bytes)
        }
    }

    override fun createFile(name: String, bytes: ByteArray): Boolean = overwriteFile(name, bytes)

    override fun renameFile(oldName: String, newName: String): Boolean {
        return try {
            val target = java.io.File(dir, newName)
            if (target.exists()) return false
            val ok = java.io.File(dir, oldName).renameTo(target)
            if (ok) {
                bytesCache.remove(oldName)
                bytesCache.remove(newName)
            }
            ok
        } catch (e: Exception) { false }
    }

    override fun dropCached(name: String) { bytesCache.remove(name) }

    override fun fileSize(name: String): Long =
        java.io.File(dir, name).takeIf { it.exists() }?.length() ?: -1L

    override fun openRead(name: String): java.io.InputStream? =
        java.io.File(dir, name).takeIf { it.exists() }?.inputStream()

    override fun openReadDescriptor(name: String): android.os.ParcelFileDescriptor? = try {
        java.io.File(dir, name).takeIf { it.exists() }
            ?.let { android.os.ParcelFileDescriptor.open(it, android.os.ParcelFileDescriptor.MODE_READ_ONLY) }
    } catch (e: Exception) { null }

    override fun copyIn(name: String, input: java.io.InputStream, onBytes: (Long) -> Unit): Boolean {
        bytesCache.remove(name)
        if (!dir.exists()) dir.mkdirs()
        val target = java.io.File(dir, name)
        val tmp = java.io.File(dir, "$name.tmp")
        return try {
            val written = tmp.outputStream().use { StreamCopy.pump(input, it, onBytes) }
            if (tmp.length() != written) { tmp.delete(); return false }
            if (target.exists() && !target.delete()) { tmp.delete(); return false }
            if (tmp.renameTo(target)) true
            else {
                val ok = tmp.inputStream().use { src -> target.outputStream().use { StreamCopy.pump(src, it) } } == written
                tmp.delete()
                ok
            }
        } catch (e: Exception) {
            tmp.delete()
            false
        }
    }

    private fun directOverwrite(target: java.io.File, bytes: ByteArray): Boolean {
        return try {
            java.io.FileOutputStream(target).use { it.write(bytes) }
            val rb = target.readBytes()
            rb.contentEquals(bytes)
        } catch (e: Exception) { false }
    }
}