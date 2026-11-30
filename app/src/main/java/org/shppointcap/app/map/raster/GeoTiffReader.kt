package org.shppointcap.app.map.raster

import java.io.ByteArrayInputStream
import java.util.zip.Inflater
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin GeoTIFF reader for Android field maps.
 *
 * Supports baseline TIFF (stripped and tiled), multiple compressions,
 * and GeoTIFF spatial tags (ModelPixelScale, ModelTiepoint, GeoKeyDirectory).
 * Decodes only the tiles/strips intersecting a requested window.
 */
class GeoTiffReader(private val data: ByteArray) {

    // ---- TIFF tag constants ----
    companion object {
        const val TAG_IMAGE_WIDTH = 256
        const val TAG_IMAGE_LENGTH = 257
        const val TAG_BITS_PER_SAMPLE = 258
        const val TAG_COMPRESSION = 259
        const val TAG_PHOTOMETRIC = 262
        const val TAG_STRIP_OFFSETS = 273
        const val TAG_SAMPLES_PER_PIXEL = 277
        const val TAG_ROWS_PER_STRIP = 278
        const val TAG_STRIP_BYTE_COUNTS = 279
        const val TAG_PLANAR_CONFIG = 284
        const val TAG_TILE_WIDTH = 322
        const val TAG_TILE_LENGTH = 323
        const val TAG_TILE_OFFSETS = 324
        const val TAG_TILE_BYTE_COUNTS = 325

        // GeoTIFF tags
        const val TAG_MODEL_PIXEL_SCALE = 33550
        const val TAG_MODEL_TIEPOINT = 33922
        const val TAG_MODEL_TRANSFORMATION = 34264
        const val TAG_GEO_KEY_DIRECTORY = 34735

        // Compression types
        const val COMP_NONE = 1
        const val COMP_LZW = 5
        const val COMP_DEFLATE = 8
        const val COMP_PACKBITS = 32773
        const val COMP_DEFLATE_ALT = 32946

        // GeoKey IDs
        const val GEO_KEY_MODEL_TYPE = 1024
        const val GEO_KEY_RASTER_TYPE = 1025
        const val GEO_KEY_GEOGRAPHIC_TYPE = 2048
        const val GEO_KEY_PROJECTED_CS_TYPE = 3072

        const val MODEL_TYPE_PROJECTED = 1
        const val MODEL_TYPE_GEOGRAPHIC = 2
    }

    // ---- TIFF header ----
    private val littleEndian: Boolean
    private val ifdOffset: Long

    // ---- Image properties ----
    var width: Int = 0
        private set
    var height: Int = 0
        private set
    var bitsPerSample: Int = 8
        private set
    var samplesPerPixel: Int = 1
        private set
    var compression: Int = COMP_NONE
        private set
    var rowsPerStrip: Int = 0
        private set
    var tileWidth: Int = 0
        private set
    var tileHeight: Int = 0
        private set

    // ---- Strip/tile offsets ----
    private var stripOffsets: LongArray = longArrayOf()
    private var stripByteCounts: LongArray = longArrayOf()
    private var tileOffsets: LongArray = longArrayOf()
    private var tileByteCounts: LongArray = longArrayOf()

    // ---- GeoTIFF spatial info ----
    var epsgCode: Int? = null
        private set
    var pixelScaleX: Double = 1.0
        private set
    var pixelScaleY: Double = 1.0
        private set
    var tiepointX: Double = 0.0  // X coordinate of tiepoint (top-left corner)
        private set
    var tiepointY: Double = 0.0  // Y coordinate of tiepoint (top-left corner)
        private set
    var tiepointI: Double = 0.0  // pixel column of tiepoint
        private set
    var tiepointJ: Double = 0.0  // pixel row of tiepoint
        private set
    var isTiled: Boolean = false
        private set

    // ---- Error state ----
    var lastError: String? = null
        private set

    init {
        if (data.size < 8) {
            lastError = "Data too small for TIFF header (need at least 8 bytes, got ${data.size})"
            // Can't return from init; set defaults and skip parsing
            littleEndian = false
            ifdOffset = 0
        } else {
            littleEndian = data[0] == 0x49.toByte() && data[1] == 0x49.toByte() // "II"
            if (!littleEndian && !(data[0] == 0x4D.toByte() && data[1] == 0x4D.toByte())) {
                lastError = "Invalid TIFF byte order (expected II or MM)"
            }
            val order = if (littleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
            val buf = ByteBuffer.wrap(data).order(order)
            val magic = buf.getShort(2).toInt() and 0xFFFF
            if (magic != 42) {
                lastError = "Invalid TIFF magic number (expected 42, got $magic)"
            }
            ifdOffset = buf.getInt(4).toLong() and 0xFFFFFFFFL

            if (lastError == null) {
                parseIFD(ifdOffset)
            }
        }
    }

    private fun parseIFD(offset: Long) {
        if (offset <= 0 || offset >= data.size) {
            lastError = "Invalid IFD offset: $offset"
            return
        }
        val order = if (littleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
        val buf = ByteBuffer.wrap(data).order(order)
        buf.position(offset.toInt())
        val numEntries = buf.getShort().toInt() and 0xFFFF

        for (i in 0 until numEntries) {
            val tag = buf.getShort().toInt() and 0xFFFF
            val type = buf.getShort().toInt() and 0xFFFF
            val count = buf.getInt()
            val valueOffset = buf.getInt()

            when (tag) {
                TAG_IMAGE_WIDTH -> width = readValueOrOffset(type, count, valueOffset, order)
                TAG_IMAGE_LENGTH -> height = readValueOrOffset(type, count, valueOffset, order)
                TAG_BITS_PER_SAMPLE -> bitsPerSample = readValueOrOffset(type, count, valueOffset, order)
                TAG_COMPRESSION -> compression = readValueOrOffset(type, count, valueOffset, order)
                TAG_SAMPLES_PER_PIXEL -> samplesPerPixel = readValueOrOffset(type, count, valueOffset, order)
                TAG_ROWS_PER_STRIP -> rowsPerStrip = readValueOrOffset(type, count, valueOffset, order)
                TAG_TILE_WIDTH -> { tileWidth = readValueOrOffset(type, count, valueOffset, order); isTiled = true }
                TAG_TILE_LENGTH -> tileHeight = readValueOrOffset(type, count, valueOffset, order)
                TAG_STRIP_OFFSETS -> stripOffsets = readLongArray(type, count, valueOffset, order)
                TAG_STRIP_BYTE_COUNTS -> stripByteCounts = readLongArray(type, count, valueOffset, order)
                TAG_TILE_OFFSETS -> tileOffsets = readLongArray(type, count, valueOffset, order)
                TAG_TILE_BYTE_COUNTS -> tileByteCounts = readLongArray(type, count, valueOffset, order)
                TAG_MODEL_PIXEL_SCALE -> parseModelPixelScale(type, count, valueOffset, order)
                TAG_MODEL_TIEPOINT -> parseModelTiepoint(type, count, valueOffset, order)
                TAG_MODEL_TRANSFORMATION -> parseModelTransformation(type, count, valueOffset, order)
                TAG_GEO_KEY_DIRECTORY -> parseGeoKeyDirectory(type, count, valueOffset, order)
            }
        }
    }

    private fun readValueOrOffset(type: Int, count: Int, valueOffset: Int, order: ByteOrder): Int {
        // For SHORT/LONG types with count=1, value is stored in the valueOffset field
        return if (count == 1 && (type == 3 || type == 4)) {
            valueOffset
        } else {
            // Read from offset
            val buf = ByteBuffer.wrap(data).order(order)
            buf.position(valueOffset)
            when (type) {
                3 -> buf.getShort().toInt() and 0xFFFF // SHORT
                4 -> buf.getInt() // LONG
                else -> valueOffset
            }
        }
    }

    private fun readLongArray(type: Int, count: Int, valueOffset: Int, order: ByteOrder): LongArray {
        val result = LongArray(count)
        val buf = ByteBuffer.wrap(data).order(order)
        if (count == 1) {
            result[0] = valueOffset.toLong() and 0xFFFFFFFFL
        } else {
            buf.position(valueOffset)
            for (i in 0 until count) {
                result[i] = when (type) {
                    3 -> (buf.getShort().toInt() and 0xFFFF).toLong() // SHORT
                    4 -> buf.getInt().toLong() and 0xFFFFFFFFL // LONG
                    else -> 0L
                }
            }
        }
        return result
    }

    private fun parseModelPixelScale(type: Int, count: Int, valueOffset: Int, order: ByteOrder) {
        val buf = ByteBuffer.wrap(data).order(order)
        buf.position(valueOffset)
        if (count >= 2) {
            pixelScaleX = buf.double
            pixelScaleY = buf.double
        }
    }

    private fun parseModelTiepoint(type: Int, count: Int, valueOffset: Int, order: ByteOrder) {
        val buf = ByteBuffer.wrap(data).order(order)
        buf.position(valueOffset)
        // Tiepoint: I, J, K, X, Y, Z (6 doubles per tiepoint)
        if (count >= 6) {
            tiepointI = buf.double
            tiepointJ = buf.double
            buf.double // K
            tiepointX = buf.double
            tiepointY = buf.double
            buf.double // Z
        }
    }

    private fun parseModelTransformation(type: Int, count: Int, valueOffset: Int, order: ByteOrder) {
        // Transformation matrix: 16 doubles (4x4). Extract translation from last column.
        if (count >= 16) {
            val buf = ByteBuffer.wrap(data).order(order)
            buf.position(valueOffset)
            val m = DoubleArray(16) { buf.double }
            // Translation is in the last column (indices 3, 7, 11)
            tiepointX = m[3]
            tiepointY = m[7]
            // Scale from matrix (approximate)
            pixelScaleX = kotlin.math.abs(m[0])
            pixelScaleY = kotlin.math.abs(m[5])
        }
    }

    private fun parseGeoKeyDirectory(type: Int, count: Int, valueOffset: Int, order: ByteOrder) {
        val buf = ByteBuffer.wrap(data).order(order)
        buf.position(valueOffset)
        // GeoKey directory: header (4 shorts) + entries (4 shorts each)
        if (count < 4) return
        val header = ShortArray(4) { buf.getShort() }
        val numEntries = header[3].toInt()
        for (i in 0 until numEntries) {
            if (buf.remaining() < 8) break
            val keyId = buf.getShort().toInt() and 0xFFFF
            val tiffTagLocation = buf.getShort().toInt() and 0xFFFF
            val count2 = buf.getShort().toInt() and 0xFFFF
            val valueOffset2 = buf.getShort().toInt() and 0xFFFF

            when (keyId) {
                GEO_KEY_PROJECTED_CS_TYPE -> {
                    if (tiffTagLocation == 0) {
                        epsgCode = valueOffset2
                    }
                }
                GEO_KEY_GEOGRAPHIC_TYPE -> {
                    if (tiffTagLocation == 0) {
                        if (epsgCode == null) epsgCode = valueOffset2
                    }
                }
            }
        }
    }

    /**
     * Decode a window of the image. Returns raw pixel bytes (uncompressed).
     * Only decodes tiles/strips that intersect the requested window.
     */
    fun decodeWindow(minCol: Int, minRow: Int, maxCol: Int, maxRow: Int): ByteArray? {
        if (lastError != null) return null
        val w = (maxCol - minCol + 1).coerceAtLeast(1)
        val h = (maxRow - minRow + 1).coerceAtLeast(1)
        val bytesPerPixel = ((bitsPerSample * samplesPerPixel + 7) / 8).coerceAtLeast(1)
        val result = ByteArray(w * h * bytesPerPixel)

        if (isTiled && tileOffsets.isNotEmpty()) {
            decodeTiledWindow(minCol, minRow, maxCol, maxRow, result, bytesPerPixel, w)
        } else if (stripOffsets.isNotEmpty()) {
            decodeStrippedWindow(minCol, minRow, maxCol, maxRow, result, bytesPerPixel, w)
        } else {
            lastError = "No strip or tile offsets found"
            return null
        }
        return result
    }

    private fun decodeTiledWindow(minCol: Int, minRow: Int, maxCol: Int, maxRow: Int, result: ByteArray, bytesPerPixel: Int, outW: Int) {
        val tilesX = (width + tileWidth - 1) / tileWidth
        for (ty in minRow / tileHeight..maxRow / tileHeight) {
            for (tx in minCol / tileWidth..maxCol / tileWidth) {
                val tileIndex = ty * tilesX + tx
                if (tileIndex >= tileOffsets.size) continue
                val offset = tileOffsets[tileIndex].toInt()
                val count = if (tileIndex < tileByteCounts.size) tileByteCounts[tileIndex].toInt() else 0
                if (offset <= 0 || offset + count > data.size) continue
                val tileData = decodeTile(data, offset, count, tileWidth, tileHeight, bytesPerPixel)
                if (tileData == null) continue
                // Copy intersecting region
                val tileCol0 = tx * tileWidth
                val tileRow0 = ty * tileHeight
                for (r in 0 until tileHeight) {
                    val srcRow = tileRow0 + r
                    if (srcRow < minRow || srcRow > maxRow) continue
                    val dstRow = srcRow - minRow
                    for (c in 0 until tileWidth) {
                        val srcCol = tileCol0 + c
                        if (srcCol < minCol || srcCol > maxCol) continue
                        val dstCol = srcCol - minCol
                        val srcIdx = (r * tileWidth + c) * bytesPerPixel
                        val dstIdx = (dstRow * outW + dstCol) * bytesPerPixel
                        for (b in 0 until bytesPerPixel) {
                            if (srcIdx + b < tileData.size && dstIdx + b < result.size) {
                                result[dstIdx + b] = tileData[srcIdx + b]
                            }
                        }
                    }
                }
            }
        }
    }

    private fun decodeStrippedWindow(minCol: Int, minRow: Int, maxCol: Int, maxRow: Int, result: ByteArray, bytesPerPixel: Int, outW: Int) {
        val stripHeight = if (rowsPerStrip > 0) rowsPerStrip else height
        val numStrips = (height + stripHeight - 1) / stripHeight
        for (stripIdx in 0 until numStrips) {
            val stripRow0 = stripIdx * stripHeight
            val stripRow1 = (stripRow0 + stripHeight).coerceAtMost(height) - 1
            if (stripRow1 < minRow || stripRow0 > maxRow) continue
            val offset = if (stripIdx < stripOffsets.size) stripOffsets[stripIdx].toInt() else continue
            val count = if (stripIdx < stripByteCounts.size) stripByteCounts[stripIdx].toInt() else 0
            if (offset <= 0 || offset + count > data.size) continue
            val stripData = decodeStrip(data, offset, count, width, stripHeight, bytesPerPixel)
            if (stripData == null) continue
            for (r in 0 until stripHeight) {
                val srcRow = stripRow0 + r
                if (srcRow >= height || srcRow < minRow || srcRow > maxRow) continue
                val dstRow = srcRow - minRow
                for (c in minCol..maxCol) {
                    if (c >= width) break
                    val dstCol = c - minCol
                    val srcIdx = (r * width + c) * bytesPerPixel
                    val dstIdx = (dstRow * outW + dstCol) * bytesPerPixel
                    for (b in 0 until bytesPerPixel) {
                        if (srcIdx + b < stripData.size && dstIdx + b < result.size) {
                            result[dstIdx + b] = stripData[srcIdx + b]
                        }
                    }
                }
            }
        }
    }

    private fun decodeTile(data: ByteArray, offset: Int, count: Int, w: Int, h: Int, bpp: Int): ByteArray? {
        val raw = data.copyOfRange(offset, (offset + count).coerceAtMost(data.size))
        return decompress(raw, w * h * bpp)
    }

    private fun decodeStrip(data: ByteArray, offset: Int, count: Int, w: Int, h: Int, bpp: Int): ByteArray? {
        val raw = data.copyOfRange(offset, (offset + count).coerceAtMost(data.size))
        return decompress(raw, w * h * bpp)
    }

    private fun decompress(raw: ByteArray, expectedSize: Int): ByteArray? {
        return when (compression) {
            COMP_NONE -> raw.copyOf(expectedSize.coerceAtMost(raw.size))
            COMP_DEFLATE, COMP_DEFLATE_ALT -> {
                try {
                    val inflater = Inflater()
                    inflater.setInput(raw)
                    val output = ByteArray(expectedSize)
                    val len = inflater.inflate(output)
                    inflater.end()
                    if (len == 0) null else output.copyOf(len.coerceAtMost(expectedSize))
                } catch (e: Exception) {
                    lastError = "Deflate decompression failed: ${e.message}"
                    null
                }
            }
            COMP_PACKBITS -> decompressPackBits(raw, expectedSize)
            COMP_LZW -> decompressLZW(raw, expectedSize)
            else -> {
                lastError = "Unsupported compression: $compression"
                null
            }
        }
    }

    private fun decompressPackBits(raw: ByteArray, expectedSize: Int): ByteArray? {
        val output = ByteArray(expectedSize)
        var srcIdx = 0
        var dstIdx = 0
        while (srcIdx < raw.size && dstIdx < expectedSize) {
            val n = raw[srcIdx++].toInt()
            if (n >= 0 && n <= 127) {
                // Literal: copy n+1 bytes
                val count = n + 1
                for (i in 0 until count) {
                    if (srcIdx < raw.size && dstIdx < expectedSize) {
                        output[dstIdx++] = raw[srcIdx++]
                    }
                }
            } else if (n >= -127 && n <= -1) {
                // Run: repeat next byte -(n-1) times (i.e., 2 to 128 times)
                val count = -(n - 1)  // = 2 - n (since n is negative, this is 2 + |n|)
                val value = if (srcIdx < raw.size) raw[srcIdx++] else 0
                for (i in 0 until count) {
                    if (dstIdx < expectedSize) output[dstIdx++] = value
                }
            } else {
                // n == -128: no-op
            }
        }
        return output
    }

    private fun decompressLZW(raw: ByteArray, expectedSize: Int): ByteArray? {
        // Simplified LZW for 8-bit data
        val output = ByteArray(expectedSize)
        var dstIdx = 0
        val dict = mutableMapOf<Int, ByteArray>()
        for (i in 0 until 256) dict[i] = byteArrayOf(i.toByte())
        var codeSize = 9
        var nextCode = 258
        var prevCode = -1
        var bitPos = 0
        var bytePos = 0

        fun readCode(): Int {
            if (bytePos >= raw.size) return -1
            var code = 0
            for (i in 0 until codeSize) {
                val bitIndex = bitPos + i
                val byteIndex = bitIndex / 8
                val bitInByte = bitIndex % 8
                if (byteIndex < raw.size) {
                    val bit = (raw[byteIndex].toInt() shr (7 - bitInByte)) and 1
                    code = (code shl 1) or bit
                }
            }
            bitPos += codeSize
            bytePos = bitPos / 8
            return code
        }

        // Clear code = 256, EOI = 257
        var code = readCode()
        while (code != 257 && code != -1 && dstIdx < expectedSize) {
            if (code == 256) {
                // Clear dictionary
                dict.clear()
                for (i in 0 until 256) dict[i] = byteArrayOf(i.toByte())
                nextCode = 258
                codeSize = 9
                code = readCode()
                if (code == 257 || code == -1) break
                if (code in dict) {
                    val entry = dict[code]!!
                    for (b in entry) {
                        if (dstIdx < expectedSize) output[dstIdx++] = b
                    }
                }
                prevCode = code
            } else if (code in dict) {
                val entry = dict[code]!!
                for (b in entry) {
                    if (dstIdx < expectedSize) output[dstIdx++] = b
                }
                if (prevCode >= 0 && prevCode in dict) {
                    val newEntry = dict[prevCode]!! + entry[0]
                    if (nextCode < 4096) dict[nextCode++] = newEntry
                    if (nextCode >= (1 shl codeSize) && codeSize < 12) codeSize++
                }
                prevCode = code
            } else if (prevCode >= 0 && prevCode in dict) {
                val entry = dict[prevCode]!!
                val newEntry = entry + entry[0]
                for (b in newEntry) {
                    if (dstIdx < expectedSize) output[dstIdx++] = b
                }
                if (nextCode < 4096) dict[nextCode++] = newEntry
                if (nextCode >= (1 shl codeSize) && codeSize < 12) codeSize++
                prevCode = code
            }
            code = readCode()
        }
        return output.copyOf(dstIdx.coerceAtMost(expectedSize))
    }

    /**
     * Get the bounding box in CRS coordinates.
     * Returns (minX, minY, maxX, maxY) or null if spatial info is missing.
     */
    fun boundingBox(): DoubleArray? {
        if (tiepointX == 0.0 && tiepointY == 0.0 && pixelScaleX == 1.0 && pixelScaleY == 1.0 && width == 0) {
            return null
        }
        val minX = tiepointX - tiepointI * pixelScaleX
        val maxY = tiepointY - tiepointJ * pixelScaleY
        val maxX = minX + width * pixelScaleX
        val minY = tiepointY + (height - tiepointJ) * pixelScaleY
        return doubleArrayOf(minX, minY, maxX, maxY)
    }

    /**
     * Convert pixel (col, row) to CRS (x, y) coordinates.
     */
    fun pixelToCrs(col: Int, row: Int): Pair<Double, Double> {
        val x = tiepointX + (col - tiepointI) * pixelScaleX
        val y = tiepointY + (row - tiepointJ) * pixelScaleY
        return x to y
    }

    /**
     * Convert CRS (x, y) to pixel (col, row) coordinates.
     */
    fun crsToPixel(x: Double, y: Double): Pair<Int, Int> {
        val col = ((x - tiepointX) / pixelScaleX + tiepointI).toInt()
        val row = ((y - tiepointY) / pixelScaleY + tiepointJ).toInt()
        return col to row
    }

    /**
     * Compute the pixel window (minCol, minRow, maxCol, maxRow) for a given
     * CRS bounding box (minX, minY, maxX, maxY). Clamps to image bounds.
     */
    fun viewportPixels(minX: Double, minY: Double, maxX: Double, maxY: Double): IntArray {
        val (c0, r0) = crsToPixel(minX, maxY)  // top-left
        // For max, subtract a tiny epsilon to avoid landing on the next pixel boundary
        val (c1, r1) = crsToPixel(maxX - 1e-9, minY + 1e-9)  // bottom-right
        val minCol = c0.coerceIn(0, (width - 1).coerceAtLeast(0))
        val minRow = r0.coerceIn(0, (height - 1).coerceAtLeast(0))
        val maxCol = c1.coerceIn(0, (width - 1).coerceAtLeast(0))
        val maxRow = r1.coerceIn(0, (height - 1).coerceAtLeast(0))
        return intArrayOf(
            minOf(minCol, maxCol), minOf(minRow, maxRow),
            maxOf(minCol, maxCol), maxOf(minRow, maxRow),
        )
    }

    /**
     * Get the EPSG code. Falls back to .tfw/.prj sidecar if embedded keys are absent.
     * @param prjText optional .prj WKT text
     */
    fun epsgFromPrj(prjText: String?): Int? {
        if (epsgCode != null && epsgCode != 0) return epsgCode
        if (prjText.isNullOrBlank()) return null
        // Handle "EPSG:4326", "EPSG 3005", "EPSG","32610" (WKT AUTHORITY format)
        var m = Regex("EPSG\\s*[: ]?\\s*(\\d{4,5})", RegexOption.IGNORE_CASE).find(prjText)
        if (m != null) return m.groupValues[1].toIntOrNull()
        m = Regex("EPSG\\s*[\",]+\\s*(\\d{4,5})", RegexOption.IGNORE_CASE).find(prjText)
        if (m != null) return m.groupValues[1].toIntOrNull()
        return null
    }
}