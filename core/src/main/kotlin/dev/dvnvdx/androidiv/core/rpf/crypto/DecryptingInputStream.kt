package dev.dvnvdx.androidiv.core.rpf.crypto

import java.io.InputStream

/**
 * Streams decryption of a 16-byte block cipher. Whole blocks are transformed; a trailing partial
 * block (only possible at the end of an entry) is passed through untouched, matching the game.
 */
class DecryptingInputStream(
    private val inner: InputStream,
    private val transform: BlockTransform,
) : InputStream() {
    private val input = ByteArray(16)
    private val output = ByteArray(16)
    private var outputPos = 0
    private var outputLen = 0
    private var eof = false

    override fun read(): Int {
        val one = ByteArray(1)
        val n = read(one, 0, 1)
        return if (n <= 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (outputPos >= outputLen) {
            if (!fill()) return -1
        }
        val n = minOf(len, outputLen - outputPos)
        System.arraycopy(output, outputPos, b, off, n)
        outputPos += n
        return n
    }

    private fun fill(): Boolean {
        if (eof) return false
        var read = 0
        while (read < 16) {
            val n = inner.read(input, read, 16 - read)
            if (n < 0) break
            read += n
        }
        if (read <= 0) {
            eof = true
            return false
        }
        if (read == 16) {
            transform.transform(input, 0)
        } else {
            eof = true
        }
        System.arraycopy(input, 0, output, 0, read)
        outputPos = 0
        outputLen = read
        return true
    }

    override fun close() = inner.close()
}
