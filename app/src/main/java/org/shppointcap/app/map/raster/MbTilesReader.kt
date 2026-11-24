package org.shppointcap.app.map.raster

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase

/**
 * Minimal in-house MBTiles reader built on the platform SQLite (D-01).
 *
 * Opens an archive read-only, exposes its metadata and tile bytes. Returns null
 * from [open] on any failure so a corrupt/unreadable archive never crashes the map.
 */
class MbTilesReader private constructor(
    private val db: SQLiteDatabase,
    val format: String,
    val minZoom: Int,
    val maxZoom: Int,
    val bounds: DoubleArray?,
    val metadata: Map<String, String>,
) {

    /**
     * Return the tile bytes for z/x/y, applying the MBTiles TMS row flip
     * (tile_row = (1 shl z) - 1 - y). Null when no row matches.
     */
    fun tile(z: Int, x: Int, y: Int): ByteArray? {
        val row = (1 shl z) - 1 - y
        var cursor: Cursor? = null
        return try {
            cursor = db.rawQuery(
                "SELECT tile_data FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=? LIMIT 1",
                arrayOf(z.toString(), x.toString(), row.toString()),
            )
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getBlob(0) else null
        } catch (e: Exception) {
            null
        } finally {
            cursor?.close()
        }
    }

    fun close() {
        try {
            db.close()
        } catch (_: Exception) {
        }
    }

    companion object {
        /** Open [path] read-only. Returns null on corrupt/unreadable/vector archives. */
        fun open(path: String): MbTilesReader? {
            var db: SQLiteDatabase? = null
            return try {
                db = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY)
                // Validate it is a real MBTiles/SQLite container.
                var hasTiles = false
                try {
                    db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='tiles'", null).use { c ->
                        hasTiles = c.count > 0
                    }
                } catch (_: Exception) {
                    hasTiles = false
                }
                if (!hasTiles) {
                    try { db.close() } catch (_: Exception) {}
                    return null
                }

                val meta = mutableMapOf<String, String>()
                try {
                    db.rawQuery("SELECT name, value FROM metadata", null).use { c ->
                        while (c.moveToNext()) {
                            val name = if (c.isNull(0)) null else c.getString(0)
                            val value = if (c.isNull(1)) "" else c.getString(1)
                            if (name != null) meta[name] = value ?: ""
                        }
                    }
                } catch (_: Exception) {
                    // metadata table may be absent; continue with empty map
                }

                val format = (meta["format"] ?: meta["tile_format"] ?: "png").trim().lowercase()

                // Reject vector tile archives.
                if (format == "pbf" || format == "mvt" || format == "vector") {
                    try {
                        db.close()
                    } catch (_: Exception) {
                    }
                    return null
                }

                var minZoom = meta["minzoom"]?.toIntOrNull()
                    ?: meta["min_zoom"]?.toIntOrNull()
                    ?: meta["minZoom"]?.toIntOrNull()
                var maxZoom = meta["maxzoom"]?.toIntOrNull()
                    ?: meta["max_zoom"]?.toIntOrNull()
                    ?: meta["maxZoom"]?.toIntOrNull()

                if (minZoom == null || maxZoom == null) {
                    try {
                        db.rawQuery("SELECT MIN(zoom_level), MAX(zoom_level) FROM tiles", null).use { c ->
                            if (c.moveToFirst()) {
                                if (minZoom == null && !c.isNull(0)) minZoom = c.getInt(0)
                                if (maxZoom == null && !c.isNull(1)) maxZoom = c.getInt(1)
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
                minZoom = minZoom ?: 0
                maxZoom = maxZoom ?: 0

                val boundsStr = meta["bounds"]
                val bounds = if (boundsStr != null) {
                    val parts = boundsStr.split(",")
                    if (parts.size == 4) {
                        try {
                            doubleArrayOf(
                                parts[0].trim().toDouble(),
                                parts[1].trim().toDouble(),
                                parts[2].trim().toDouble(),
                                parts[3].trim().toDouble(),
                            )
                        } catch (_: Exception) {
                            null
                        }
                    } else null
                } else null

                MbTilesReader(db, format, minZoom, maxZoom, bounds, meta)
            } catch (e: Exception) {
                try {
                    db?.close()
                } catch (_: Exception) {
                }
                null
            }
        }
    }
}
