package dev.dvnvdx.androidiv.core.rpf

import dev.dvnvdx.androidiv.core.rpf.crypto.AesCipher
import dev.dvnvdx.androidiv.core.rpf.crypto.NgCipher
import java.io.File

/**
 * Key material required to open retail (encrypted) archives.
 *
 * GTA V stores the NG keys and lookup tables in its executable, and OpenIV/CodeWalker can export
 * them as the four files below. AndroidIV never ships this material; the user imports it from the
 * copy of the game they own.
 */
class RpfKeys private constructor(
    val aesKey: ByteArray?,
    private val ngKeys: Array<IntArray>?,
    private val ngTables: Array<Array<IntArray>>?,
    private val hashLut: ByteArray?,
) {
    val hasAes: Boolean get() = aesKey != null
    val hasNg: Boolean get() = ngKeys != null && ngTables != null && hashLut != null

    fun requireAes(): ByteArray =
        aesKey ?: throw RpfKeyException("This archive is AES encrypted. Import the GTA V AES key first.")

    fun requireNg(): Array<Array<IntArray>> =
        ngTables ?: throw RpfKeyException("This archive is NG encrypted. Import the GTA V NG key files first.")

    /**
     * The archive cipher's name hash. The 256-byte lookup table maps each byte before mixing.
     */
    fun nameHash(name: String): Int {
        val lut = hashLut ?: throw RpfKeyException("NG key material is not loaded.")
        var h = 0
        for (byte in name.toByteArray(Charsets.ISO_8859_1)) {
            val mapped = lut[byte.toInt() and 0xFF].toInt() and 0xFF
            val t = 1025 * (mapped + h)
            h = (t ushr 6) xor t
        }
        val n = 9 * h
        return 32769 * ((n ushr 11) xor n)
    }

    /** Selects one of the 101 NG keys by entry name and size, matching the engine. */
    fun ngKey(name: String, length: Long): IntArray {
        val keys = ngKeys ?: throw RpfKeyException("NG key material is not loaded.")
        val sum = (nameHash(name).toLong() and 0xFFFF_FFFFL) +
            (length and 0xFFFF_FFFFL) + 61L
        val index = (sum % NG_KEY_COUNT).toInt()
        return keys[index]
    }

    fun decryptNg(data: ByteArray, name: String, length: Long) {
        NgCipher.decrypt(data, ngKey(name, length), requireNg())
    }

    fun decryptAes(data: ByteArray) {
        AesCipher.decrypt(data, requireAes())
    }

    fun encryptAes(data: ByteArray) {
        AesCipher.encrypt(data, requireAes())
    }

    companion object {
        const val NG_KEY_COUNT = 101
        const val NG_KEY_BYTES = 272
        const val NG_ROUNDS = 17
        const val NG_TABLES_PER_ROUND = 16
        const val NG_TABLE_ENTRIES = 256

        const val NG_KEYS_FILE = "gtav_ng_key.dat"
        const val NG_TABLES_FILE = "gtav_ng_decrypt_tables.dat"
        const val HASH_LUT_FILE = "gtav_hash_lut.dat"
        const val AES_KEY_FILE = "gtav_aes_key.dat"

        /** No key material. OPEN and NONE archives still open normally. */
        val NONE = RpfKeys(null, null, null, null)

        fun fromDirectory(directory: File): RpfKeys {
            fun read(name: String): ByteArray? {
                val file = File(directory, name)
                return if (file.isFile) file.readBytes() else null
            }
            return fromMaterials(
                ngKeys = read(NG_KEYS_FILE),
                ngTables = read(NG_TABLES_FILE),
                hashLut = read(HASH_LUT_FILE),
                aesKey = read(AES_KEY_FILE),
            )
        }

        fun fromMaterials(
            ngKeys: ByteArray?,
            ngTables: ByteArray?,
            hashLut: ByteArray?,
            aesKey: ByteArray?,
        ): RpfKeys {
            val keyArrays = ngKeys?.let { bytes ->
                requireSize(NG_KEYS_FILE, bytes, NG_KEY_COUNT * NG_KEY_BYTES)
                Array(NG_KEY_COUNT) { key ->
                    IntArray(NgCipher.WORDS_PER_KEY) { word ->
                        val at = key * NG_KEY_BYTES + word * 4
                        readIntLe(bytes, at)
                    }
                }
            }
            val tableArrays = ngTables?.let { bytes ->
                requireSize(
                    NG_TABLES_FILE,
                    bytes,
                    NG_ROUNDS * NG_TABLES_PER_ROUND * NG_TABLE_ENTRIES * 4,
                )
                Array(NG_ROUNDS) { round ->
                    Array(NG_TABLES_PER_ROUND) { table ->
                        IntArray(NG_TABLE_ENTRIES) { entry ->
                            val at = ((round * NG_TABLES_PER_ROUND + table) * NG_TABLE_ENTRIES + entry) * 4
                            readIntLe(bytes, at)
                        }
                    }
                }
            }
            val lut = hashLut?.also { requireSize(HASH_LUT_FILE, it, 256) }
            val aes = aesKey?.also { requireSize(AES_KEY_FILE, it, 32) }

            // Partial NG material is almost always a mistake; refuse it rather than fail later.
            val ngParts = listOf(ngKeys, ngTables, hashLut).count { it != null }
            if (ngParts in 1..2) {
                throw RpfKeyException(
                    "NG key material is incomplete. Import all three files: $NG_KEYS_FILE, " +
                        "$NG_TABLES_FILE and $HASH_LUT_FILE.",
                )
            }
            return RpfKeys(aes, keyArrays, tableArrays, lut)
        }

        private fun requireSize(name: String, bytes: ByteArray, expected: Int) {
            if (bytes.size != expected) {
                throw RpfKeyException("$name is ${bytes.size} bytes, expected $expected.")
            }
        }

        private fun readIntLe(bytes: ByteArray, offset: Int): Int =
            (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }
}
