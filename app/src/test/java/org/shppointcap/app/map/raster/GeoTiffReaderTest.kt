package org.shppointcap.app.map.raster

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GeoTiffReaderTest {

    /**
     * Build a minimal little-endian stripped TIFF with GeoTIFF tags.
     * 4x4 pixels, 8-bit grayscale, uncompressed.
     */
    private fun buildStrippedTiff(
        width: Int = 4,
        height: Int = 4,
        epsg: Int = 32610,
        tiepointX: Double = 500000.0,
        tiepointY: Double = 5600000.0,
        scaleX: Double = 1.0,
        scaleY: Double = 1.0,
    ): ByteArray {
        val order = ByteOrder.LITTLE_ENDIAN
        val buf = ByteBuffer.allocate(4096).order(order)

        // TIFF header (8 bytes)
        buf.put(0x49.toByte()) // 'I'
        buf.put(0x49.toByte()) // 'I'
        buf.putShort(42) // magic
        buf.putInt(8) // IFD offset

        // IFD at offset 8
        // We'll build IFD entries. Count them first.
        val entries = mutableListOf<Triple<Int, Int, Int>>() // tag, type, count
        // We need to know offsets. Let's build in two passes.

        // First, compute IFD size
        val ifdStart = 8
        // Tags we'll include:
        val tags = mutableListOf<Int>()
        tags.add(GeoTiffReader.TAG_IMAGE_WIDTH)
        tags.add(GeoTiffReader.TAG_IMAGE_LENGTH)
        tags.add(GeoTiffReader.TAG_BITS_PER_SAMPLE)
        tags.add(GeoTiffReader.TAG_COMPRESSION)
        tags.add(GeoTiffReader.TAG_PHOTOMETRIC)
        tags.add(GeoTiffReader.TAG_STRIP_OFFSETS)
        tags.add(GeoTiffReader.TAG_SAMPLES_PER_PIXEL)
        tags.add(GeoTiffReader.TAG_ROWS_PER_STRIP)
        tags.add(GeoTiffReader.TAG_STRIP_BYTE_COUNTS)
        tags.add(GeoTiffReader.TAG_MODEL_PIXEL_SCALE)
        tags.add(GeoTiffReader.TAG_MODEL_TIEPOINT)
        tags.add(GeoTiffReader.TAG_GEO_KEY_DIRECTORY)

        val numEntries = tags.size
        val ifdSize = 2 + numEntries * 12 + 4 // count + entries + next IFD offset
        val dataStart = ifdStart + ifdSize

        // Layout data after IFD
        var dataOffset = dataStart
        // Pixel data: width * height bytes (8-bit grayscale)
        val pixelDataOffset = dataOffset
        dataOffset += width * height
        // BitsPerSample value (stored inline as SHORT)
        // ModelPixelScale: 3 doubles
        val scaleOffset = dataOffset
        dataOffset += 3 * 8
        // ModelTiepoint: 6 doubles
        val tiepointOffset = dataOffset
        dataOffset += 6 * 8
        // GeoKeyDirectory: 4 (header) + 4 (one entry) shorts = 8 shorts = 16 bytes
        val geoKeyOffset = dataOffset
        dataOffset += 16

        // Write IFD
        buf.position(ifdStart)
        buf.putShort(numEntries.toShort())
        for (tag in tags) {
            buf.putShort(tag.toShort())
            when (tag) {
                GeoTiffReader.TAG_IMAGE_WIDTH, GeoTiffReader.TAG_IMAGE_LENGTH,
                GeoTiffReader.TAG_BITS_PER_SAMPLE, GeoTiffReader.TAG_COMPRESSION,
                GeoTiffReader.TAG_PHOTOMETRIC, GeoTiffReader.TAG_SAMPLES_PER_PIXEL,
                GeoTiffReader.TAG_ROWS_PER_STRIP -> {
                    buf.putShort(3) // SHORT type
                    buf.putInt(1) // count
                    when (tag) {
                        GeoTiffReader.TAG_IMAGE_WIDTH -> buf.putInt(width)
                        GeoTiffReader.TAG_IMAGE_LENGTH -> buf.putInt(height)
                        GeoTiffReader.TAG_BITS_PER_SAMPLE -> buf.putInt(8)
                        GeoTiffReader.TAG_COMPRESSION -> buf.putInt(1) // none
                        GeoTiffReader.TAG_PHOTOMETRIC -> buf.putInt(1) // min is black
                        GeoTiffReader.TAG_SAMPLES_PER_PIXEL -> buf.putInt(1)
                        GeoTiffReader.TAG_ROWS_PER_STRIP -> buf.putInt(height)
                    }
                }
                GeoTiffReader.TAG_STRIP_OFFSETS -> {
                    buf.putShort(4) // LONG type
                    buf.putInt(1) // count
                    buf.putInt(pixelDataOffset)
                }
                GeoTiffReader.TAG_STRIP_BYTE_COUNTS -> {
                    buf.putShort(4) // LONG type
                    buf.putInt(1) // count
                    buf.putInt(width * height)
                }
                GeoTiffReader.TAG_MODEL_PIXEL_SCALE -> {
                    buf.putShort(12) // DOUBLE type
                    buf.putInt(3) // count
                    buf.putInt(scaleOffset)
                }
                GeoTiffReader.TAG_MODEL_TIEPOINT -> {
                    buf.putShort(12) // DOUBLE type
                    buf.putInt(6) // count
                    buf.putInt(tiepointOffset)
                }
                GeoTiffReader.TAG_GEO_KEY_DIRECTORY -> {
                    buf.putShort(3) // SHORT type
                    buf.putInt(8) // count (4 header + 4 entry)
                    buf.putInt(geoKeyOffset)
                }
            }
        }
        buf.putInt(0) // next IFD offset

        // Write pixel data (simple gradient)
        buf.position(pixelDataOffset)
        for (i in 0 until width * height) {
            buf.put((i % 256).toByte())
        }

        // Write ModelPixelScale
        buf.position(scaleOffset)
        buf.putDouble(scaleX)
        buf.putDouble(-scaleY) // scaleY is negative in GeoTIFF
        buf.putDouble(0.0)

        // Write ModelTiepoint
        buf.position(tiepointOffset)
        buf.putDouble(0.0) // I
        buf.putDouble(0.0) // J
        buf.putDouble(0.0) // K
        buf.putDouble(tiepointX) // X
        buf.putDouble(tiepointY) // Y
        buf.putDouble(0.0) // Z

        // Write GeoKeyDirectory
        buf.position(geoKeyOffset)
        // Header: keyDirectoryVersion, keyRevision, minorRevision, numKeys
        buf.putShort(1) // version
        buf.putShort(1) // revision
        buf.putShort(0) // minor revision
        buf.putShort(1) // num keys
        // Entry: keyId, tiffTagLocation, count, valueOffset
        buf.putShort(GeoTiffReader.GEO_KEY_PROJECTED_CS_TYPE.toShort())
        buf.putShort(0) // location 0 = inline
        buf.putShort(1) // count
        buf.putShort(epsg.toShort())

        val result = ByteArray(buf.position())
        buf.flip()
        buf.get(result)
        return result
    }

    @Test
    fun parseStrippedTiff() {
        val data = buildStrippedTiff()
        val reader = GeoTiffReader(data)
        assertNull(reader.lastError)
        assertEquals(4, reader.width)
        assertEquals(4, reader.height)
        assertEquals(8, reader.bitsPerSample)
        assertEquals(1, reader.samplesPerPixel)
        assertEquals(GeoTiffReader.COMP_NONE, reader.compression)
    }

    @Test
    fun parseGeoKeys() {
        val data = buildStrippedTiff(epsg = 32610)
        val reader = GeoTiffReader(data)
        assertNull(reader.lastError)
        assertEquals(32610, reader.epsgCode)
    }

    @Test
    fun parsePixelScale() {
        val data = buildStrippedTiff(scaleX = 2.0, scaleY = 2.0)
        val reader = GeoTiffReader(data)
        assertNull(reader.lastError)
        assertEquals(2.0, reader.pixelScaleX, 1e-9)
        assertEquals(-2.0, reader.pixelScaleY, 1e-9)
    }

    @Test
    fun parseTiepoint() {
        val data = buildStrippedTiff(tiepointX = 500000.0, tiepointY = 5600000.0)
        val reader = GeoTiffReader(data)
        assertNull(reader.lastError)
        assertEquals(500000.0, reader.tiepointX, 1e-9)
        assertEquals(5600000.0, reader.tiepointY, 1e-9)
    }

    @Test
    fun boundingBox() {
        val data = buildStrippedTiff(width = 4, height = 4, tiepointX = 500000.0, tiepointY = 5600000.0, scaleX = 1.0, scaleY = 1.0)
        val reader = GeoTiffReader(data)
        val bbox = reader.boundingBox()
        assertNotNull(bbox)
        bbox!!
        assertEquals(500000.0, bbox[0], 1e-9) // minX
        assertEquals(5599996.0, bbox[1], 1e-9) // minY (5600000 - 4*1)
        assertEquals(500004.0, bbox[2], 1e-9) // maxX
        assertEquals(5600000.0, bbox[3], 1e-9) // maxY
    }

    @Test
    fun pixelToCrs() {
        val data = buildStrippedTiff(tiepointX = 500000.0, tiepointY = 5600000.0, scaleX = 2.0, scaleY = 2.0)
        val reader = GeoTiffReader(data)
        val (x, y) = reader.pixelToCrs(1, 1)
        // x = 500000 + (1-0)*2 = 500002
        // y = 5600000 - (1-0)*2 = 5599998
        assertEquals(500002.0, x, 1e-9)
        assertEquals(5599998.0, y, 1e-9)
    }

    @Test
    fun crsToPixel() {
        val data = buildStrippedTiff(tiepointX = 500000.0, tiepointY = 5600000.0, scaleX = 2.0, scaleY = 2.0)
        val reader = GeoTiffReader(data)
        val (col, row) = reader.crsToPixel(500002.0, 5599998.0)
        assertEquals(1, col)
        assertEquals(1, row)
    }

    @Test
    fun decodeWindow() {
        val data = buildStrippedTiff(width = 4, height = 4)
        val reader = GeoTiffReader(data)
        val window = reader.decodeWindow(0, 0, 1, 1)
        assertNotNull(window)
        window!!
        assertEquals(4, window.size) // 2x2 pixels * 1 byte
    }

    @Test
    fun decodeFullImage() {
        val data = buildStrippedTiff(width = 4, height = 4)
        val reader = GeoTiffReader(data)
        val window = reader.decodeWindow(0, 0, 3, 3)
        assertNotNull(window)
        window!!
        assertEquals(16, window.size) // 4x4 pixels * 1 byte
    }

    @Test
    fun invalidTiffMagic() {
        val data = ByteArray(100)
        val reader = GeoTiffReader(data)
        assertNotNull(reader.lastError)
    }

    @Test
    fun emptyData() {
        val reader = GeoTiffReader(ByteArray(0))
        assertNotNull(reader.lastError)
    }

    @Test
    fun epsgFromPrjFallback() {
        val data = buildStrippedTiff(epsg = 0) // no embedded EPSG
        val reader = GeoTiffReader(data)
        val epsg = reader.epsgFromPrj("PROJCS[\"WGS 84 UTM Zone 10N\",AUTHORITY[\"EPSG\",\"32610\"]]")
        assertEquals(32610, epsg)
    }

    @Test
    fun epsgFromEmbeddedTakesPrecedence() {
        val data = buildStrippedTiff(epsg = 32610)
        val reader = GeoTiffReader(data)
        val epsg = reader.epsgFromPrj("EPSG:4326")
        assertEquals(32610, epsg) // embedded takes precedence
    }

    @Test
    fun viewportPixels() {
        val data = buildStrippedTiff(width = 4, height = 4, tiepointX = 500000.0, tiepointY = 5600000.0, scaleX = 1.0, scaleY = 1.0)
        val reader = GeoTiffReader(data)
        // Viewport covering the whole image
        val vp = reader.viewportPixels(500000.0, 5599996.0, 500004.0, 5600000.0)
        assertEquals(0, vp[0]) // minCol
        assertEquals(0, vp[1]) // minRow
        assertEquals(3, vp[2]) // maxCol
        assertEquals(3, vp[3]) // maxRow
    }

    @Test
    fun viewportPixelsPartial() {
        val data = buildStrippedTiff(width = 4, height = 4, tiepointX = 500000.0, tiepointY = 5600000.0, scaleX = 1.0, scaleY = 1.0)
        val reader = GeoTiffReader(data)
        // Viewport covering top-left 2x2
        val vp = reader.viewportPixels(500000.0, 5599998.0, 500002.0, 5600000.0)
        assertEquals(0, vp[0]) // minCol
        assertEquals(0, vp[1]) // minRow
        assertEquals(1, vp[2]) // maxCol
        assertEquals(1, vp[3]) // maxRow
    }

    @Test
    fun bigEndianTiff() {
        // Build a minimal big-endian TIFF
        val buf = ByteBuffer.allocate(256).order(ByteOrder.BIG_ENDIAN)
        buf.put(0x4D.toByte()) // 'M'
        buf.put(0x4D.toByte()) // 'M'
        buf.putShort(42)
        buf.putInt(8) // IFD offset
        // IFD with 2 entries
        buf.position(8)
        buf.putShort(2)
        // ImageWidth = 2
        buf.putShort(256); buf.putShort(3); buf.putInt(1); buf.putInt(2)
        // ImageLength = 2
        buf.putShort(257); buf.putShort(3); buf.putInt(1); buf.putInt(2)
        buf.putInt(0) // next IFD
        val data = ByteArray(buf.position())
        buf.flip()
        buf.get(data)
        val reader = GeoTiffReader(data)
        assertNull(reader.lastError)
        assertEquals(2, reader.width)
        assertEquals(2, reader.height)
    }
}