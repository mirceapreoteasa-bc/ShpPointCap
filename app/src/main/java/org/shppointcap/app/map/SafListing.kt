package org.shppointcap.app.map

import android.content.Context
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile

/**
 * Lists a storage-framework folder with one provider query.
 *
 * `DocumentFile.listFiles()` returns children that know only their address: asking each one for its
 * name is another cross-process query, so a folder of 150 layer files cost about 150 queries (over a
 * second on the BV5200, at every cold start). This asks for the id and name of every child at once.
 * If the provider refuses the query, it falls back to the slow listing.
 */
object SafListing {
    fun children(context: Context, dir: DocumentFile): Map<String, DocumentFile> {
        val ctx = context.applicationContext
        val dirUri = dir.uri
        return try {
            val parentId = DocumentsContract.getDocumentId(dirUri)
            val query = DocumentsContract.buildChildDocumentsUriUsingTree(dirUri, parentId)
            val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val out = LinkedHashMap<String, DocumentFile>()
            val cursor = ctx.contentResolver.query(query, cols, null, null, null) ?: return slow(dir)
            cursor.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    // documentfile 1.0.1 takes a document address here and keeps it as that child
                    val doc = DocumentFile.fromTreeUri(ctx, DocumentsContract.buildDocumentUriUsingTree(dirUri, id)) ?: continue
                    out[name] = doc
                }
            }
            out
        } catch (e: Exception) {
            slow(dir)
        }
    }

    private fun slow(dir: DocumentFile): Map<String, DocumentFile> =
        try { dir.listFiles().mapNotNull { f -> f.name?.let { it to f } }.toMap() } catch (e: Exception) { emptyMap() }
}
