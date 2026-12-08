package dev.dvnvdx.androidiv.core.rpf.crypto

/**
 * The block cipher used by a [DecryptingInputStream]. Implementations must transform exactly
 * one 16-byte block in place.
 */
fun interface BlockTransform {
    fun transform(block: ByteArray, offset: Int)
}
