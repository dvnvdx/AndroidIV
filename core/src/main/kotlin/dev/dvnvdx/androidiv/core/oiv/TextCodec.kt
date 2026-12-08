package dev.dvnvdx.androidiv.core.oiv

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

internal data class DecodedText(
    val text: String,
    val charset: Charset,
    val bom: ByteArray,
)

/** Decodes game text files, preferring UTF-8 and falling back to Windows-1252. */
internal object TextCodec {
    private val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val utf16leBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
    private val utf16beBom = byteArrayOf(0xFE.toByte(), 0xFF.toByte())

    fun decode(bytes: ByteArray): DecodedText {
        if (bytes.startsWith(utf8Bom)) {
            return DecodedText(String(bytes, 3, bytes.size - 3, Charsets.UTF_8), Charsets.UTF_8, utf8Bom)
        }
        if (bytes.startsWith(utf16leBom)) {
            return DecodedText(String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE), Charsets.UTF_16LE, utf16leBom)
        }
        if (bytes.startsWith(utf16beBom)) {
            return DecodedText(String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE), Charsets.UTF_16BE, utf16beBom)
        }
        return try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            DecodedText(decoder.decode(ByteBuffer.wrap(bytes)).toString(), Charsets.UTF_8, ByteArray(0))
        } catch (_: CharacterCodingException) {
            val windows = Charset.forName("windows-1252")
            DecodedText(String(bytes, windows), windows, ByteArray(0))
        }
    }

    fun encode(text: String, decoded: DecodedText): ByteArray =
        decoded.bom + text.toByteArray(decoded.charset)

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean {
        if (size < prefix.size) return false
        for (i in prefix.indices) if (this[i] != prefix[i]) return false
        return true
    }
}
