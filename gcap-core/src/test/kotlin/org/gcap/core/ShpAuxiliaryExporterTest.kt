package org.gcap.core

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShpAuxiliaryExporterTest {

    class MemStorage : GCapStorage {
        val files = mutableMapOf<String, ByteArray>()
        override fun listDatNames(): List<String> = files.keys.map { it.removeSuffix(".dat") }
        override fun readBytes(name: String): ByteArray? = files[name]
        override fun writeBytes(name: String, bytes: ByteArray): Boolean { files[name] = bytes; return true }
        override fun writeSubFolderBytes(subFolder: String, name: String, bytes: ByteArray): Boolean {
            files["$subFolder/$name"] = bytes; return true
        }
        override fun delete(name: String) { files.remove(name) }
        override fun describe(): String = "mem"
    }

    @Test
    fun writeCrsSidecarsCreatesPrjAndCpg() {
        val storage = MemStorage()
        val ok = ShpAuxiliaryExporter.writeCrsSidecars(storage, "points")
        assertTrue(ok)
        assertTrue(storage.files.containsKey("GPS_MAP/points.prj"))
        assertTrue(storage.files.containsKey("GPS_MAP/points.cpg"))
        val prj = String(storage.files["GPS_MAP/points.prj"]!!, Charsets.US_ASCII)
        assertTrue(prj.contains("UTM_Zone_10N"))
        assertTrue(prj.contains("Central_Meridian\",-123.0"))
        assertArrayEquals("UTF-8\n".toByteArray(Charsets.US_ASCII), storage.files["GPS_MAP/points.cpg"])
    }

    @Test
    fun writeCrsSidecarsIsCreateIfMissing() {
        val storage = MemStorage()
        val sentinel = byteArrayOf(1, 2, 3)
        storage.files["GPS_MAP/points.prj"] = sentinel
        ShpAuxiliaryExporter.writeCrsSidecars(storage, "points")
        assertArrayEquals(sentinel, storage.files["GPS_MAP/points.prj"])
        assertTrue(storage.files.containsKey("GPS_MAP/points.cpg"))
    }

    @Test
    fun writeAuxFilesCreatesFullSet() {
        val storage = MemStorage()
        ShpAuxiliaryExporter.writeAuxFiles(storage, "points")
        assertTrue(storage.files.containsKey("GPS_MAP/points.prj"))
        assertTrue(storage.files.containsKey("GPS_MAP/points.cpg"))
        assertTrue(storage.files.containsKey("GPS_MAP/points.shp.xml"))
        assertTrue(storage.files.containsKey("GPS_MAP/points.apl"))
    }

    @Test
    fun sidecarByteIdentityOnRepeatedCrsWrite() {
        val storage = MemStorage()
        ShpAuxiliaryExporter.writeCrsSidecars(storage, "points")
        val prjBefore = storage.files["GPS_MAP/points.prj"]!!.copyOf()
        val cpgBefore = storage.files["GPS_MAP/points.cpg"]!!.copyOf()
        ShpAuxiliaryExporter.writeCrsSidecars(storage, "points")
        assertArrayEquals(prjBefore, storage.files["GPS_MAP/points.prj"])
        assertArrayEquals(cpgBefore, storage.files["GPS_MAP/points.cpg"])
    }

    @Test
    fun sidecarMissingDetected() {
        val storage = MemStorage()
        ShpAuxiliaryExporter.writeCrsSidecars(storage, "points")
        storage.files.remove("GPS_MAP/points.prj")
        val ok = ShpAuxiliaryExporter.writeCrsSidecars(storage, "points")
        assertTrue(ok)
        assertTrue(storage.files.containsKey("GPS_MAP/points.prj"))
        val prj = String(storage.files["GPS_MAP/points.prj"]!!, Charsets.US_ASCII)
        assertTrue(prj.contains("UTM_Zone_10N"))
    }

    @Test
    fun writeCrsSidecarsDoesNotOverwriteExistingCpg() {
        val storage = MemStorage()
        val sentinel = byteArrayOf(9, 8, 7)
        storage.files["GPS_MAP/points.cpg"] = sentinel
        ShpAuxiliaryExporter.writeCrsSidecars(storage, "points")
        assertArrayEquals(sentinel, storage.files["GPS_MAP/points.cpg"])
        assertTrue(storage.files.containsKey("GPS_MAP/points.prj"))
    }

    @Test
    fun sidecarChangedDetected() {
        val storage = MemStorage()
        val altered = "ALTERED".toByteArray()
        storage.files["GPS_MAP/points.prj"] = altered
        ShpAuxiliaryExporter.writeCrsSidecars(storage, "points")
        assertArrayEquals(altered, storage.files["GPS_MAP/points.prj"])
    }

    @Test
    fun fullAuxSetByteIdentity() {
        val storage = MemStorage()
        ShpAuxiliaryExporter.writeAuxFiles(storage, "points")
        val snapshot = storage.files.mapValues { it.value.copyOf() }
        ShpAuxiliaryExporter.writeAuxFiles(storage, "points")
        for (k in snapshot.keys) {
            assertArrayEquals(snapshot[k], storage.files[k])
        }
    }
}
