package dev.dvnvdx.androidiv.core.rpf.crypto

import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256 ECB with no padding. RPF7 encrypts the table of contents and encrypted entries
 * in whole 16-byte blocks; a trailing partial block is left in the clear.
 */
object AesCipher {
    private const val TRANSFORMATION = "AES/ECB/NoPadding"

    fun decrypt(data: ByteArray, key: ByteArray) = transform(data, key, Cipher.DECRYPT_MODE)

    fun encrypt(data: ByteArray, key: ByteArray) = transform(data, key, Cipher.ENCRYPT_MODE)

    private fun transform(data: ByteArray, key: ByteArray, mode: Int) {
        require(key.size == 32) { "AES-256 key must be 32 bytes, got ${key.size}" }
        val full = data.size - (data.size % 16)
        if (full == 0) return
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(mode, SecretKeySpec(key, "AES"))
        val out = cipher.doFinal(data, 0, full)
        System.arraycopy(out, 0, data, 0, full)
    }
}
