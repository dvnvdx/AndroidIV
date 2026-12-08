package dev.dvnvdx.androidiv.core.rpf

/** Encryption tag stored in the 16-byte RPF7 header. */
enum class RpfEncryption(val word: Int) {
    /** Unencrypted table of contents written by some tools. */
    NONE(0x00000000),

    /** Unencrypted table of contents, marked with the ASCII bytes "OPEN" (OpenIV's mod format). */
    OPEN(0x4E45504F),

    /** AES-256 ECB encrypted table of contents. */
    AES(0x0FFFFFF9),

    /** Rockstar's "next gen" 17-round table cipher. */
    NG(0x0FEFFFFF);

    companion object {
        fun fromWord(word: Int): RpfEncryption? = entries.firstOrNull { it.word == word }
    }
}
