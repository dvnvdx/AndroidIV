package dev.dvnvdx.androidiv.core.rpf

import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Random-access bytes. Backed by a [FileChannel] in production and by a byte array in tests.
 */
interface RpfSource : Closeable {
    val size: Long

    fun readAt(position: Long, dest: ByteArray, offset: Int, length: Int)

    fun openRange(position: Long, length: Long): InputStream
}

class ChannelRpfSource(private val channel: FileChannel) : RpfSource {
    override val size: Long = channel.size()

    override fun readAt(position: Long, dest: ByteArray, offset: Int, length: Int) {
        var pos = position
        var off = offset
        var remaining = length
        while (remaining > 0) {
            val n = channel.read(ByteBuffer.wrap(dest, off, remaining), pos)
            if (n < 0) throw EOFException("Unexpected end of RPF at $pos")
            if (n == 0) continue
            pos += n
            off += n
            remaining -= n
        }
    }

    override fun openRange(position: Long, length: Long): InputStream =
        RangeStream(position, length)

    private inner class RangeStream(start: Long, private var remaining: Long) : InputStream() {
        private var position = start
        private val single = ByteArray(1)

        override fun read(): Int {
            if (remaining <= 0) return -1
            readAt(position, single, 0, 1)
            position++
            remaining--
            return single[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0) return -1
            val n = minOf(len.toLong(), remaining).toInt()
            readAt(position, b, off, n)
            position += n
            remaining -= n
            return n
        }

        override fun close() = Unit
    }

    override fun close() = channel.close()
}

class ByteArrayRpfSource(private val bytes: ByteArray) : RpfSource {
    override val size: Long get() = bytes.size.toLong()

    override fun readAt(position: Long, dest: ByteArray, offset: Int, length: Int) {
        if (position < 0 || position + length > bytes.size) {
            throw EOFException("Read outside byte array: $position+$length of ${bytes.size}")
        }
        System.arraycopy(bytes, position.toInt(), dest, offset, length)
    }

    override fun openRange(position: Long, length: Long): InputStream {
        if (position < 0 || position + length > bytes.size) {
            throw EOFException("Range outside byte array: $position+$length of ${bytes.size}")
        }
        return ByteArrayInputStream(bytes, position.toInt(), length.toInt())
    }

    override fun close() = Unit
}
