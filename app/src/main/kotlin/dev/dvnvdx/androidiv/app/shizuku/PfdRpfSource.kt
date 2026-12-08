package dev.dvnvdx.androidiv.app.shizuku

import android.os.ParcelFileDescriptor
import android.system.Os
import dev.dvnvdx.androidiv.core.rpf.RpfSource
import java.io.EOFException
import java.io.InputStream

/**
 * Random-access RPF source over a file descriptor received from the privileged service. Reading
 * with [Os.pread] keeps the archive open without copying multi-gigabyte files into app storage.
 */
class PfdRpfSource(private val descriptor: ParcelFileDescriptor) : RpfSource {
    private val fd = descriptor.fileDescriptor
    private val fileSize: Long = Os.fstat(fd).st_size

    override val size: Long get() = fileSize

    override fun readAt(position: Long, dest: ByteArray, offset: Int, length: Int) {
        if (length <= 0) return
        var pos = position
        var off = offset
        var remaining = length
        while (remaining > 0) {
            val read = Os.pread(fd, dest, off, remaining, pos)
            if (read <= 0) {
                throw EOFException("Unexpected end of file at $pos (wanted $remaining more bytes).")
            }
            pos += read
            off += read
            remaining -= read
        }
    }

    override fun openRange(position: Long, length: Long): InputStream = RangeStream(position, length)

    private inner class RangeStream(
        private var position: Long,
        private var remaining: Long,
    ) : InputStream() {
        private val single = ByteArray(1)

        override fun read(): Int {
            val n = read(single, 0, 1)
            return if (n < 0) -1 else single[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0) return -1
            val count = minOf(len.toLong(), remaining).toInt()
            readAt(position, b, off, count)
            position += count
            remaining -= count
            return count
        }
    }

    override fun close() {
        descriptor.close()
    }
}
