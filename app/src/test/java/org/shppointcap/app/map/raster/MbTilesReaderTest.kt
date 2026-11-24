package org.shppointcap.app.map.raster

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class MbTilesReaderTest {

    private fun tempDb(): File {
        val dir = RuntimeEnvironment.getApplication().cacheDir
        val f = File(dir, "test_${System.nanoTime()}.mbtiles")
        if (f.exists()) f.delete()
        return f
    }

    private fun buildArchive(f: File, tileBytes: ByteArray = byteArrayOf(1, 2, 3, 4)) {
        val db = SQLiteDatabase.openOrCreateDatabase(f.absolutePath, null)
        db.execSQL("CREATE TABLE metadata (name TEXT, value TEXT)")
        db.execSQL("CREATE TABLE tiles (zoom_level INTEGER, tile_column INTEGER, tile_row INTEGER, tile_data BLOB)")
        db.execSQL("INSERT INTO metadata VALUES ('format','png')")
        db.execSQL("INSERT INTO metadata VALUES ('minzoom','0')")
        db.execSQL("INSERT INTO metadata VALUES ('maxzoom','2')")
        db.execSQL("INSERT INTO metadata VALUES ('bounds','-180.0,-85.0,180.0,85.0')")
        // z=0, x=0, y=0 -> TMS row = (1<<0)-1-0 = 0
        db.execSQL("INSERT INTO tiles VALUES (0,0,0,?)", arrayOf(tileBytes))
        db.close()
    }

    @Test
    fun opensAndReadsMetadataAndTile() {
        val f = tempDb()
        buildArchive(f)
        val reader = MbTilesReader.open(f.absolutePath)
        assertNotNull(reader)
        reader!!
        assertEquals("png", reader.format)
        assertEquals(0, reader.minZoom)
        assertEquals(2, reader.maxZoom)
        assertNotNull(reader.bounds)
        val bytes = reader.tile(0, 0, 0)
        assertNotNull(bytes)
        assertEquals(4, bytes!!.size)
        reader.close()
        f.delete()
    }

    @Test
    fun corruptFileReturnsNull() {
        val f = tempDb()
        f.writeText("not a sqlite database")
        val reader = MbTilesReader.open(f.absolutePath)
        assertNull(reader)
        f.delete()
    }

    @Test
    fun missingFileReturnsNull() {
        val f = File(RuntimeEnvironment.getApplication().cacheDir, "does_not_exist_${System.nanoTime()}.mbtiles")
        assertNull(MbTilesReader.open(f.absolutePath))
    }

    @Test
    fun vectorArchiveRejected() {
        val f = tempDb()
        val db = SQLiteDatabase.openOrCreateDatabase(f.absolutePath, null)
        db.execSQL("CREATE TABLE metadata (name TEXT, value TEXT)")
        db.execSQL("CREATE TABLE tiles (zoom_level INTEGER, tile_column INTEGER, tile_row INTEGER, tile_data BLOB)")
        db.execSQL("INSERT INTO metadata VALUES ('format','pbf')")
        db.close()
        assertNull(MbTilesReader.open(f.absolutePath))
        f.delete()
    }

    @Test
    fun tmsRowFlipNotDoubleCounted() {
        val f = tempDb()
        val db = SQLiteDatabase.openOrCreateDatabase(f.absolutePath, null)
        db.execSQL("CREATE TABLE metadata (name TEXT, value TEXT)")
        db.execSQL("CREATE TABLE tiles (zoom_level INTEGER, tile_column INTEGER, tile_row INTEGER, tile_data BLOB)")
        db.execSQL("INSERT INTO metadata VALUES ('format','png')")
        // insert at flipped row for z=1,x=0,y=1 -> row = (1<<1)-1-1 = 0
        db.execSQL("INSERT INTO tiles VALUES (1,0,0,?)", arrayOf(byteArrayOf(9, 9)))
        db.close()
        // reopen with metadata missing -> min/max from tiles
        val reader = MbTilesReader.open(f.absolutePath)
        assertNotNull(reader)
        reader!!
        // tile(1,0,1) should flip to row 0 and find bytes
        assertNotNull(reader.tile(1, 0, 1))
        // tile(1,0,0) flips to row 1, absent
        assertNull(reader.tile(1, 0, 0))
        reader.close()
        f.delete()
    }
}
