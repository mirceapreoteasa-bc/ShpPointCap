package org.shppointcap.app.map.raster

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater

/**
 * Pure-Kotlin GeoTIFF reader for Android field maps.
 *
 * Supports baseline TIFF (stripped and tiled), multiple compressions,
 * GeoTIFF spatial tags, and multi-IFD overviews (COG/pyramid).
 * Decodes only the tiles/strips intersecting a requested window.
 */
class GeoTiffReader(private val data: ByteArray) {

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
        const val TAG_TILE_WIDTH = 322
        const val TAG_TILE_LENGTH = 323
        const val TAG_TILE_OFFSETS = 324
        const val TAG_TILE_BYTE_COUNTS = 325
        const val TAG_MODEL_PIXEL_SCALE = 33550
        const val TAG_MODEL_TIEPOINT = 33922
        const val TAG_MODEL_TRANSFORMATION = 34264
        const val TAG_GEO_KEY_DIRECTORY = 34735
        const val TAG_NEW_SUBFILE_TYPE = 254

        const val COMP_NONE = 1
        const val COMP_LZW = 5
        const val COMP_DEFLATE = 8
        const val COMP_PACKBITS = 32773
        const val COMP_DEFLATE_ALT = 32946

        const val GEO_KEY_PROJECTED_CS_TYPE = 3072
        const val GEO_KEY_GEOGRAPHIC_TYPE = 2048

        const val SUBFILE_TYPE_REDUCED = 1

        val IMAGE_FORMATS = setOf("png", "jpg", "jpeg", "webp", "tif", "tiff", "geotiff", "")
    }

    data class IfdLevel(
        val ifdOffset: Long,
        val isNewSubfileType: Int,
        val width: Int,
        val height: Int,
        val bitsPerSample: Int,
        val samplesPerPixel: Int,
        val compression: Int,
        val rowsPerStrip: Int,
        val tileWidth: Int,
        val tileHeight: Int,
        val isTiled: Boolean,
        val stripOffsets: LongArray,
        val stripByteCounts: LongArray,
        val tileOffsets: LongArray,
        val tileByteCounts: LongArray,
        val pixelScaleX: Double,
        val pixelScaleY: Double,
        val tiepointX: Double,
        val tiepointY: Double,
        val tiepointI: Double,
        val tiepointJ: Double,
        val epsgCode: Int?,
        val isOverview: Boolean,
    )

    private var littleEndian: Boolean = false
    private var firstIfdOffset: Long = 0
    private val levels = mutableListOf<IfdLevel>()
    private var activeLevelIndex: Int = 0

    var lastError: String? = null
        private set

    init {
        if (data.size < 8) {
            lastError = "Data too small for TIFF header"
        } else {
            littleEndian = data[0] == 0x49.toByte() && data[1] == 0x49.toByte()
            if (!littleEndian && !(data[0] == 0x4D.toByte() && data[1] == 0x4D.toByte())) {
                lastError = "Invalid TIFF byte order"
            } else {
                val order = if (littleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
                val buf = ByteBuffer.wrap(data).order(order)
                val magic = buf.getShort(2).toInt() and 0xFFFF
                if (magic != 42) {
                    lastError = "Invalid TIFF magic number"
                } else {
                    firstIfdOffset = buf.getInt(4).toLong() and 0xFFFFFFFFL
                    parseIfdChain(firstIfdOffset)
                    if (levels.isEmpty()) lastError = "No valid IFDs found"
                }
            }
        }
    }

    private fun parseIfdChain(startOffset: Long) {
        var offset = startOffset
        val visited = mutableSetOf<Long>()
        while (offset > 0 && offset < data.size && offset !in visited) {
            visited.add(offset)
            val level = parseSingleIfd(offset)
            if (level != null) levels.add(level)
            val order = if (littleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
            val buf = ByteBuffer.wrap(data).order(order)
            if (offset + 2 > data.size) break
            buf.position(offset.toInt())
            val numEntries = buf.getShort().toInt() and 0xFFFF
            val nextPos = offset.toInt() + 2 + numEntries * 12
            if (nextPos + 4 > data.size) break
            buf.position(nextPos)
            offset = buf.getInt().toLong() and 0xFFFFFFFFL
        }
    }

    private fun parseSingleIfd(offset: Long): IfdLevel? {
        if (offset <= 0 || offset >= data.size) return null
        val order = if (littleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
        val buf = ByteBuffer.wrap(data).order(order)
        try {
            buf.position(offset.toInt())
            val numEntries = buf.getShort().toInt() and 0xFFFF
            if (numEntries == 0 || numEntries > 1000) return null

            var newSubfileType = 0; var width = 0; var height = 0
            var bitsPerSample = 8; var samplesPerPixel = 1; var compression = COMP_NONE
            var rowsPerStrip = 0; var tileWidth = 0; var tileHeight = 0; var isTiled = false
            var stripOffsets = longArrayOf(); var stripByteCounts = longArrayOf()
            var tileOffsets = longArrayOf(); var tileByteCounts = longArrayOf()
            var pixelScaleX = 1.0; var pixelScaleY = 1.0
            var tiepointX = 0.0; var tiepointY = 0.0; var tiepointI = 0.0; var tiepointJ = 0.0
            var epsgCode: Int? = null

            for (i in 0 until numEntries) {
                if (buf.remaining() < 12) break
                val tag = buf.getShort().toInt() and 0xFFFF
                val type = buf.getShort().toInt() and 0xFFFF
                val count = buf.getInt()
                val valueOffset = buf.getInt()
                when (tag) {
                    TAG_NEW_SUBFILE_TYPE -> newSubfileType = readValue(type, count, valueOffset, order)
                    TAG_IMAGE_WIDTH -> width = readValue(type, count, valueOffset, order)
                    TAG_IMAGE_LENGTH -> height = readValue(type, count, valueOffset, order)
                    TAG_BITS_PER_SAMPLE -> bitsPerSample = readValue(type, count, valueOffset, order)
                    TAG_COMPRESSION -> compression = readValue(type, count, valueOffset, order)
                    TAG_SAMPLES_PER_PIXEL -> samplesPerPixel = readValue(type, count, valueOffset, order)
                    TAG_ROWS_PER_STRIP -> rowsPerStrip = readValue(type, count, valueOffset, order)
                    TAG_TILE_WIDTH -> { tileWidth = readValue(type, count, valueOffset, order); isTiled = true }
                    TAG_TILE_LENGTH -> tileHeight = readValue(type, count, valueOffset, order)
                    TAG_STRIP_OFFSETS -> stripOffsets = readLongArray(type, count, valueOffset, order)
                    TAG_STRIP_BYTE_COUNTS -> stripByteCounts = readLongArray(type, count, valueOffset, order)
                    TAG_TILE_OFFSETS -> tileOffsets = readLongArray(type, count, valueOffset, order)
                    TAG_TILE_BYTE_COUNTS -> tileByteCounts = readLongArray(type, count, valueOffset, order)
                    TAG_MODEL_PIXEL_SCALE -> {
                        val b = ByteBuffer.wrap(data).order(order); b.position(valueOffset)
                        if (count >= 2) { pixelScaleX = b.double; pixelScaleY = b.double }
                    }
                    TAG_MODEL_TIEPOINT -> {
                        val b = ByteBuffer.wrap(data).order(order); b.position(valueOffset)
                        if (count >= 6) {
                            tiepointI = b.double; tiepointJ = b.double; b.double
                            tiepointX = b.double; tiepointY = b.double; b.double
                        }
                    }
                    TAG_MODEL_TRANSFORMATION -> {
                        val b = ByteBuffer.wrap(data).order(order); b.position(valueOffset)
                        if (count >= 16) {
                            val m = DoubleArray(16) { b.double }
                            tiepointX = m[3]; tiepointY = m[7]
                            pixelScaleX = kotlin.math.abs(m[0]); pixelScaleY = kotlin.math.abs(m[5])
                        }
                    }
                    TAG_GEO_KEY_DIRECTORY -> {
                        val b = ByteBuffer.wrap(data).order(order); b.position(valueOffset)
                        if (count >= 4) {
                            val header = ShortArray(4) { b.getShort() }
                            val numKeys = header[3].toInt()
                            for (k in 0 until numKeys) {
                                if (b.remaining() < 8) break
                                val keyId = b.getShort().toInt() and 0xFFFF
                                val tiffTagLocation = b.getShort().toInt() and 0xFFFF
                                val count2 = b.getShort().toInt() and 0xFFFF
                                val valueOffset2 = b.getShort().toInt() and 0xFFFF
                                when (keyId) {
                                    3072 -> if (tiffTagLocation == 0 && valueOffset2 != 0) epsgCode = valueOffset2
                                    2048 -> if (tiffTagLocation == 0 && valueOffset2 != 0 && epsgCode == null) epsgCode = valueOffset2
                                }
                            }
                        }
                    }
                }
            }

            if (width <= 0 || height <= 0) return null

            return IfdLevel(
                ifdOffset = offset,
                isNewSubfileType = newSubfileType,
                width = width, height = height,
                bitsPerSample = bitsPerSample, samplesPerPixel = samplesPerPixel,
                compression = compression,
                rowsPerStrip = if (rowsPerStrip > 0) rowsPerStrip else height,
                tileWidth = if (tileWidth > 0) tileWidth else width,
                tileHeight = if (tileHeight > 0) tileHeight else height,
                isTiled = isTiled,
                stripOffsets = stripOffsets, stripByteCounts = stripByteCounts,
                tileOffsets = tileOffsets, tileByteCounts = tileByteCounts,
                pixelScaleX = pixelScaleX, pixelScaleY = pixelScaleY,
                tiepointX = tiepointX, tiepointY = tiepointY,
                tiepointI = tiepointI, tiepointJ = tiepointJ,
                epsgCode = epsgCode,
                isOverview = (newSubfileType and SUBFILE_TYPE_REDUCED) != 0,
            )
        } catch (e: Exception) {
            return null
        }
    }

    private fun readValue(type: Int, count: Int, valueOffset: Int, order: ByteOrder): Int {
        return if (count == 1 && (type == 3 || type == 4)) valueOffset
        else {
            val buf = ByteBuffer.wrap(data).order(order)
            buf.position(valueOffset)
            when (type) { 3 -> buf.getShort().toInt() and 0xFFFF; 4 -> buf.getInt(); else -> valueOffset }
        }
    }

    private fun readLongArray(type: Int, count: Int, valueOffset: Int, order: ByteOrder): LongArray {
        val result = LongArray(count)
        val buf = ByteBuffer.wrap(data).order(order)
        if (count == 1) result[0] = valueOffset.toLong() and 0xFFFFFFFFL
        else {
            buf.position(valueOffset)
            for (i in 0 until count) {
                result[i] = when (type) {
                    3 -> (buf.getShort().toInt() and 0xFFFF).toLong()
                    4 -> buf.getInt().toLong() and 0xFFFFFFFFL
                    else -> 0L
                }
            }
        }
        return result
    }

    // ---- Public API (delegates to active level) ----

    val levelCount: Int get() = levels.size
    val currentLevel: IfdLevel? get() = levels.getOrNull(activeLevelIndex)

    val width: Int get() = currentLevel?.width ?: 0
    val height: Int get() = currentLevel?.height ?: 0
    val bitsPerSample: Int get() = currentLevel?.bitsPerSample ?: 8
    val samplesPerPixel: Int get() = currentLevel?.samplesPerPixel ?: 1
    val compression: Int get() = currentLevel?.compression ?: 1
    val rowsPerStrip: Int get() = currentLevel?.rowsPerStrip ?: 0
    val tileWidth: Int get() = currentLevel?.tileWidth ?: 0
    val tileHeight: Int get() = currentLevel?.tileHeight ?: 0
    val isTiled: Boolean get() = currentLevel?.isTiled ?: false
    val stripOffsets: LongArray get() = currentLevel?.stripOffsets ?: longArrayOf()
    val stripByteCounts: LongArray get() = currentLevel?.stripByteCounts ?: longArrayOf()
    val tileOffsets: LongArray get() = currentLevel?.tileOffsets ?: longArrayOf()
    val tileByteCounts: LongArray get() = currentLevel?.tileByteCounts ?: longArrayOf()
    val pixelScaleX: Double get() = currentLevel?.pixelScaleX ?: 1.0
    val pixelScaleY: Double get() = currentLevel?.pixelScaleY ?: 1.0
    val tiepointX: Double get() = currentLevel?.tiepointX ?: 0.0
    val tiepointY: Double get() = currentLevel?.tiepointY ?: 0.0
    val tiepointI: Double get() = currentLevel?.tiepointI ?: 0.0
    val tiepointJ: Double get() = currentLevel?.tiepointJ ?: 0.0
    val epsgCode: Int? get() = currentLevel?.epsgCode

    fun selectOverview(targetMetersPerPixel: Double): Int {
        if (levels.size <= 1) { activeLevelIndex = 0; return 0 }
        var best = 0
        for (i in 1 until levels.size) {
            val level = levels[i]
            val levelRes = kotlin.math.abs(level.pixelScaleX)
            if (levelRes <= targetMetersPerPixel) best = i else break
        }
        activeLevelIndex = best
        return best
    }

    fun resetToFullRes() { activeLevelIndex = 0 }
    fun activeLevelIndex(): Int = activeLevelIndex
    fun levels(): List<IfdLevel> = levels.toList()

    fun boundingBox(): DoubleArray? {
        val level = currentLevel ?: return null
        if (level.width == 0 || level.height == 0) return null
        val minX = level.tiepointX - level.tiepointI * level.pixelScaleX
        val maxY = level.tiepointY - level.tiepointJ * level.pixelScaleY
        val maxX = minX + level.width * level.pixelScaleX
        val minY = level.tiepointY + (level.height - level.tiepointJ) * level.pixelScaleY
        return doubleArrayOf(minX, minY, maxX, maxY)
    }

    fun pixelToCrs(col: Int, row: Int): Pair<Double, Double> {
        val level = currentLevel ?: return 0.0 to 0.0
        val x = level.tiepointX + (col - level.tiepointI) * level.pixelScaleX
        val y = level.tiepointY + (row - level.tiepointJ) * level.pixelScaleY
        return x to y
    }

    fun crsToPixel(x: Double, y: Double): Pair<Int, Int> {
        val level = currentLevel ?: return 0 to 0
        val col = ((x - level.tiepointX) / level.pixelScaleX + level.tiepointI).toInt()
        val row = ((y - level.tiepointY) / level.pixelScaleY + level.tiepointJ).toInt()
        return col to row
    }

    fun viewportPixels(minX: Double, minY: Double, maxX: Double, maxY: Double): IntArray {
        val level = currentLevel ?: return intArrayOf(0, 0, 0, 0)
        val (c0, r0) = crsToPixel(minX, maxY)
        val (c1, r1) = crsToPixel(maxX - 1e-9, minY + 1e-9)
        val minCol = c0.coerceIn(0, (level.width - 1).coerceAtLeast(0))
        val minRow = r0.coerceIn(0, (level.height - 1).coerceAtLeast(0))
        val maxCol = c1.coerceIn(0, (level.width - 1).coerceAtLeast(0))
        val maxRow = r1.coerceIn(0, (level.height - 1).coerceAtLeast(0))
        return intArrayOf(minOf(minCol, maxCol), minOf(minRow, maxRow), maxOf(minCol, maxCol), maxOf(minRow, maxRow))
    }

    fun epsgFromPrj(prjText: String?): Int? {
        val level = currentLevel ?: return null
        if (level.epsgCode != null && level.epsgCode != 0) return level.epsgCode
        if (prjText.isNullOrBlank()) return null
        var m = Regex("EPSG\\s*[: ]?\\s*(\\d{4,5})", RegexOption.IGNORE_CASE).find(prjText)
        if (m != null) return m.groupValues[1].toIntOrNull()
        m = Regex("EPSG\\s*[\",]+\\s*(\\d{4,5})", RegexOption.IGNORE_CASE).find(prjText)
        if (m != null) return m.groupValues[1].toIntOrNull()
        return null
    }

    fun decodeWindow(minCol: Int, minRow: Int, maxCol: Int, maxRow: Int): ByteArray? {
        if (lastError != null) return null
        val level = currentLevel ?: return null
        val w = (maxCol - minCol + 1).coerceAtLeast(1)
        val h = (maxRow - minRow + 1).coerceAtLeast(1)
        val bytesPerPixel = ((level.bitsPerSample * level.samplesPerPixel + 7) / 8).coerceAtLeast(1)
        val result = ByteArray(w * h * bytesPerPixel)
        if (level.isTiled && level.tileOffsets.isNotEmpty()) {
            decodeTiledWindow(level, minCol, minRow, maxCol, maxRow, result, bytesPerPixel, w)
        } else if (level.stripOffsets.isNotEmpty()) {
            decodeStrippedWindow(level, minCol, minRow, maxCol, maxRow, result, bytesPerPixel, w)
        } else {
            lastError = "No strip or tile offsets found"
            return null
        }
        return result
    }

    private fun decodeTiledWindow(level: IfdLevel, minCol: Int, minRow: Int, maxCol: Int, maxRow: Int, result: ByteArray, bytesPerPixel: Int, outW: Int) {
        val tilesX = (level.width + level.tileWidth - 1) / level.tileWidth
        for (ty in minRow / level.tileHeight..maxRow / level.tileHeight) {
            for (tx in minCol / level.tileWidth..maxCol / level.tileWidth) {
                val tileIndex = ty * tilesX + tx
                if (tileIndex >= level.tileOffsets.size) continue
                val offset = level.tileOffsets[tileIndex].toInt()
                val count = if (tileIndex < level.tileByteCounts.size) level.tileByteCounts[tileIndex].toInt() else 0
                if (offset <= 0 || offset + count > data.size) continue
                val tileData = decodeTile(data, offset, count, level.tileWidth, level.tileHeight, bytesPerPixel, level.compression)
                if (tileData == null) continue
                val tileCol0 = tx * level.tileWidth
                val tileRow0 = ty * level.tileHeight
                for (r in 0 until level.tileHeight) {
                    val srcRow = tileRow0 + r
                    if (srcRow < minRow || srcRow > maxRow || srcRow >= level.height) continue
                    val dstRow = srcRow - minRow
                    for (c in 0 until level.tileWidth) {
                        val srcCol = tileCol0 + c
                        if (srcCol < minCol || srcCol > maxCol || srcCol >= level.width) continue
                        val dstCol = srcCol - minCol
                        val srcIdx = (r * level.tileWidth + c) * bytesPerPixel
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

    private fun decodeStrippedWindow(level: IfdLevel, minCol: Int, minRow: Int, maxCol: Int, maxRow: Int, result: ByteArray, bytesPerPixel: Int, outW: Int) {
        val stripHeight = if (level.rowsPerStrip > 0) level.rowsPerStrip else level.height
        val numStrips = (level.height + stripHeight - 1) / stripHeight
        for (stripIdx in 0 until numStrips) {
            val stripRow0 = stripIdx * stripHeight
            val stripRow1 = (stripRow0 + stripHeight).coerceAtMost(level.height) - 1
            if (stripRow1 < minRow || stripRow0 > maxRow) continue
            val offset = if (stripIdx < level.stripOffsets.size) level.stripOffsets[stripIdx].toInt() else continue
            val count = if (stripIdx < level.stripByteCounts.size) level.stripByteCounts[stripIdx].toInt() else 0
            if (offset <= 0 || offset + count > data.size) continue
            val stripData = decodeStrip(data, offset, count, level.width, stripHeight, bytesPerPixel, level.compression)
            if (stripData == null) continue
            for (r in 0 until stripHeight) {
                val srcRow = stripRow0 + r
                if (srcRow >= level.height || srcRow < minRow || srcRow > maxRow) continue
                val dstRow = srcRow - minRow
                for (c in minCol..maxCol) {
                    if (c >= level.width) break
                    val dstCol = c - minCol
                    val srcIdx = (r * level.width + c) * bytesPerPixel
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

    private fun decodeTile(data: ByteArray, offset: Int, count: Int, w: Int, h: Int, bpp: Int, compression: Int): ByteArray? {
        val raw = data.copyOfRange(offset, (offset + count).coerceAtMost(data.size))
        return decompress(raw, w * h * bpp, compression)
    }

    private fun decodeStrip(data: ByteArray, offset: Int, count: Int, w: Int, h: Int, bpp: Int, compression: Int): ByteArray? {
        val raw = data.copyOfRange(offset, (offset + count).coerceAtMost(data.size))
        return decompress(raw, w * h * bpp, compression)
    }

    private fun decompress(raw: ByteArray, expectedSize: Int, compression: Int): ByteArray? {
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
                val count = n + 1
                for (i in 0 until count) {
                    if (srcIdx < raw.size && dstIdx < expectedSize) {
                        output[dstIdx++] = raw[srcIdx++]
                    }
                }
            } else if (n >= -127 && n <= -1) {
                val count = -(n - 1)
                val value = if (srcIdx < raw.size) raw[srcIdx++] else 0
                for (i in 0 until count) {
                    if (dstIdx < expectedSize) output[dstIdx++] = value
                }
            }
        }
        return output
    }

    private fun decompressLZW(raw: ByteArray, expectedSize: Int): ByteArray? {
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

        var code = readCode()
        while (code != 257 && code != -1 && dstIdx < expectedSize) {
            if (code == 256) {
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
}