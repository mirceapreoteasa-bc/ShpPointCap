package org.shppointcap.app.map

import org.json.JSONObject

object IntegrityManifest {
    fun sha256(bytes: ByteArray): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val digest = md.digest(bytes)
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    /** SHA-256 and byte count of a stream, read in small chunks (never the whole file at once). */
    fun hashStream(input: java.io.InputStream): Pair<String, Long> {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (n == 0) continue
            md.update(buf, 0, n)
            total += n
        }
        return md.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) } to total
    }

    /**
     * Same manifest as [build], but each file is streamed through the hash in
     * chunks, so a very large layer costs no more memory than a small one.
     * [onFile] is told which file (1-based) is about to be hashed.
     */
    fun buildStreaming(
        fileNames: List<String>,
        open: (String) -> java.io.InputStream?,
        onFile: (index: Int, total: Int, name: String) -> Unit = { _, _, _ -> },
    ): String {
        val filesObj = JSONObject()
        val sorted = fileNames.sorted()
        for ((i, name) in sorted.withIndex()) {
            onFile(i + 1, sorted.size, name)
            val (sha, size) = try {
                open(name)?.use { hashStream(it) }
            } catch (e: java.io.IOException) { null } ?: continue
            val entry = JSONObject()
            entry.put("sha256", sha)
            entry.put("size", size)
            filesObj.put(name, entry)
        }
        val root = JSONObject()
        root.put("generated", System.currentTimeMillis())
        root.put("files", filesObj)
        return root.toString(2)
    }

    fun build(fileNames: List<String>, read: (String) -> ByteArray?): String {
        val filesObj = JSONObject()
        for (name in fileNames.sorted()) {
            val bytes = read(name) ?: continue
            val entry = JSONObject()
            entry.put("sha256", sha256(bytes))
            entry.put("size", bytes.size)
            filesObj.put(name, entry)
        }
        val root = JSONObject()
        root.put("generated", System.currentTimeMillis())
        root.put("files", filesObj)
        return root.toString(2)
    }
}
