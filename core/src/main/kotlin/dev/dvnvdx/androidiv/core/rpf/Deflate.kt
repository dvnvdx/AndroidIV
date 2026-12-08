package dev.dvnvdx.androidiv.core.rpf

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/** Raw DEFLATE helpers (RPF7 uses deflate without a zlib header). */
object Deflate {
    fun inflate(input: InputStream, expectedSize: Long? = null): InputStream {
        @Suppress("UNUSED_PARAMETER")
        val unused = expectedSize
        return InflaterInputStream(input, Inflater(true), 64 * 1024)
    }

    fun inflate(data: ByteArray, expectedSize: Long? = null): ByteArray {
        val out = ByteArrayOutputStream(
            if (expectedSize != null && expectedSize in 0..Int.MAX_VALUE.toLong()) expectedSize.toInt() else 64 * 1024,
        )
        inflate(data.inputStream(), expectedSize).use { it.copyTo(out, 64 * 1024) }
        return out.toByteArray()
    }

    fun compress(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(maxOf(64, data.size / 2))
        DeflaterOutputStream(out, Deflater(Deflater.BEST_COMPRESSION, true), 64 * 1024).use {
            it.write(data)
        }
        return out.toByteArray()
    }
}
