package dev.dvnvdx.androidiv.core.rpf.crypto

/**
 * GTA V's "NG" block cipher, used for the table of contents and encrypted entries of retail
 * archives. Only decryption tables are available from the game, so AndroidIV can read NG data
 * but always writes unencrypted (OPEN) archives.
 *
 * Every round is four xor'ed table lookups plus a round key. Rounds 0, 1 and 16 mix consecutive
 * bytes; the other rounds mix diagonally, like a ShiftRows step.
 */
object NgCipher {
    const val ROUNDS = 17
    const val WORDS_PER_KEY = 68

    private val DIAGONAL = arrayOf(
        intArrayOf(0, 7, 10, 13),
        intArrayOf(1, 4, 11, 14),
        intArrayOf(2, 5, 8, 15),
        intArrayOf(3, 6, 9, 12),
    )

    /** Decrypt [data] in place, leaving a trailing partial block untouched. */
    fun decrypt(data: ByteArray, key: IntArray, tables: Array<Array<IntArray>>) {
        require(key.size == WORDS_PER_KEY) { "NG key must have $WORDS_PER_KEY words" }
        require(tables.size == ROUNDS) { "NG tables must have $ROUNDS rounds" }
        var offset = 0
        while (offset + 16 <= data.size) {
            decryptBlock(data, offset, key, tables)
            offset += 16
        }
    }

    /** Decrypt one 16-byte block at [offset] in place. */
    fun decryptBlock(data: ByteArray, offset: Int, key: IntArray, tables: Array<Array<IntArray>>) {
        var current = ByteArray(16)
        System.arraycopy(data, offset, current, 0, 16)

        var next = ByteArray(16)
        for (round in 0 until ROUNDS) {
            val picks = if (round < 2 || round == ROUNDS - 1) null else DIAGONAL
            val tablesForRound = tables[round]
            for (word in 0 until 4) {
                val p0: Int
                val p1: Int
                val p2: Int
                val p3: Int
                if (picks == null) {
                    p0 = word * 4
                    p1 = p0 + 1
                    p2 = p0 + 2
                    p3 = p0 + 3
                } else {
                    val pick = picks[word]
                    p0 = pick[0]
                    p1 = pick[1]
                    p2 = pick[2]
                    p3 = pick[3]
                }
                var x = key[round * 4 + word]
                x = x xor tablesForRound[p0][current[p0].toInt() and 0xFF]
                x = x xor tablesForRound[p1][current[p1].toInt() and 0xFF]
                x = x xor tablesForRound[p2][current[p2].toInt() and 0xFF]
                x = x xor tablesForRound[p3][current[p3].toInt() and 0xFF]
                next[word * 4] = (x ushr 0).toByte()
                next[word * 4 + 1] = (x ushr 8).toByte()
                next[word * 4 + 2] = (x ushr 16).toByte()
                next[word * 4 + 3] = (x ushr 24).toByte()
            }
            val swap = current
            current = next
            next = swap
        }
        System.arraycopy(current, 0, data, offset, 16)
    }
}
