package org.shppointcap.app.map

import java.io.InputStream
import java.io.OutputStream

/**
 * Chunked file copying and comparing. Nothing here ever holds more than a
 * couple of small buffers, so a 20 MB (or 200 MB) shapefile costs the same
 * memory as a 2 KB one.
 */
object StreamCopy {
    const val CHUNK = 64 * 1024

    /** Copy [input] to [output] in chunks; returns the byte count. [onBytes] gets the running total. */
    fun pump(input: InputStream, output: OutputStream, onBytes: (Long) -> Unit = {}): Long {
        val buf = ByteArray(CHUNK)
        var total = 0L
        var zeroes = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (n == 0) {
                // Some providers spuriously return 0; give up rather than spin forever.
                if (++zeroes > 100) throw java.io.IOException("source stopped delivering data")
                continue
            }
            zeroes = 0
            output.write(buf, 0, n)
            total += n
            onBytes(total)
        }
        output.flush()
        return total
    }

    /** Number of bytes in [input], read in chunks and discarded. */
    fun countBytes(input: InputStream): Long {
        val buf = ByteArray(CHUNK)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
        }
        return total
    }

    /** True when both streams hold exactly the same bytes; stops at the first difference. */
    fun sameContent(a: InputStream, b: InputStream): Boolean {
        val bufA = ByteArray(CHUNK)
        val bufB = ByteArray(CHUNK)
        while (true) {
            val na = fill(a, bufA)
            val nb = fill(b, bufB)
            if (na != nb) return false
            if (na == 0) return true
            for (i in 0 until na) if (bufA[i] != bufB[i]) return false
        }
    }

    /** Read until [buf] is full or the stream ends; providers may return short reads. */
    private fun fill(input: InputStream, buf: ByteArray): Int {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) break
            off += n
        }
        return off
    }
}
