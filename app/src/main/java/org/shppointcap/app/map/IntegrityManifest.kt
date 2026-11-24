package org.shppointcap.app.map

import org.json.JSONObject

object IntegrityManifest {
    fun sha256(bytes: ByteArray): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val digest = md.digest(bytes)
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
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
