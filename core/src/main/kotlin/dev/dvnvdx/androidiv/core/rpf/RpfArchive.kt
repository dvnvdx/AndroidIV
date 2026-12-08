package dev.dvnvdx.androidiv.core.rpf

import dev.dvnvdx.androidiv.core.rpf.crypto.BlockTransform
import dev.dvnvdx.androidiv.core.rpf.crypto.DecryptingInputStream
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * A parsed RPF7 archive. The tree is mutable; call [RpfWriter.write] to serialise it again.
 * The archive keeps [source] open until [close] because existing entries are read lazily.
 */
class RpfArchive private constructor(
    val name: String,
    val encryption: RpfEncryption,
    val root: RpfDir,
    private val source: RpfSource?,
    val keys: RpfKeys,
    val size: Long,
) : Closeable {

    fun find(path: String): RpfNode? = root.find(path)

    fun findFile(path: String): RpfFile? = find(path) as? RpfFile

    fun extractBytes(file: RpfFile): ByteArray = readFile(file).use { it.readBytes() }

    /**
     * Opens the logical file contents:
     * - binary entries are decrypted and inflated to their real contents;
     * - resource entries are decrypted and returned as the `RSC7` + deflated blob that OpenIV
     *   imports and exports.
     */
    fun readFile(file: RpfFile): InputStream {
        var stream = openRaw(file)
        if (file is RpfBinaryFile && file.storedSize > 0) {
            stream = InflaterInputStream(stream, Inflater(true), BUFFER_SIZE)
        }
        return stream
    }

    /**
     * Opens the raw on-disk bytes of an entry, decrypting them if the source archive used a
     * cipher. Unlike [readFile], binary entries stay deflated and resources are not touched.
     */
    fun openRaw(file: RpfFile): InputStream {
        var stream = file.payload.open()
        if (file.originalEncrypted) {
            val keyLength = when (file) {
                is RpfBinaryFile -> file.uncompressedSize
                is RpfResourceFile -> file.onDiskSize
            }
            stream = DecryptingInputStream(stream, blockTransform(file, keyLength))
        }
        return stream
    }

    fun copyFileTo(file: RpfFile, destination: File) {
        destination.parentFile?.mkdirs()
        readFile(file).use { input ->
            destination.outputStream().buffered(BUFFER_SIZE).use { output ->
                input.copyTo(output, BUFFER_SIZE)
            }
        }
    }

    private fun blockTransform(file: RpfFile, keyLength: Long): BlockTransform {
        return when (encryption) {
            RpfEncryption.AES -> aesTransform(keys.requireAes())
            RpfEncryption.NG -> {
                val key = keys.ngKey(file.name, keyLength)
                val tables = keys.requireNg()
                BlockTransform { block, offset -> NgCipherDecrypt(block, offset, key, tables) }
            }
            else -> {
                // An OPEN archive can still carry encrypted entries written by another tool.
                if (keys.hasAes) {
                    aesTransform(keys.requireAes())
                } else {
                    val key = keys.ngKey(file.name, keyLength)
                    val tables = keys.requireNg()
                    BlockTransform { block, offset -> NgCipherDecrypt(block, offset, key, tables) }
                }
            }
        }
    }

    override fun close() {
        source?.close()
    }

    companion object {
        private const val BUFFER_SIZE = 64 * 1024
        private const val MAGIC = 0x52504637
        private const val DIRECTORY_IDENT = 0x7FFFFF00
        private const val MAX_ENTRIES = 8_000_000
        private const val MAX_NAME_BYTES = 1024

        fun open(source: RpfSource, keys: RpfKeys = RpfKeys.NONE, name: String = ""): RpfArchive {
            val header = ByteArray(16)
            source.readAt(0, header, 0, 16)
            val magic = readIntLe(header, 0)
            if (magic != MAGIC) {
                throw RpfException("Not an RPF7 archive (magic 0x${magic.toUInt().toString(16)}).")
            }
            val entryCount = readIntLe(header, 4).toLong() and 0xFFFF_FFFFL
            val namesWord = readIntLe(header, 8)
            val namesLength = (namesWord and 0x0FFF_FFFF).toLong()
            val encryptionWord = readIntLe(header, 12)
            val encryption = RpfEncryption.fromWord(encryptionWord)
                ?: throw RpfException("Unknown RPF7 encryption tag 0x${encryptionWord.toUInt().toString(16)}.")

            if (entryCount <= 0 || entryCount > MAX_ENTRIES) {
                throw RpfException("Invalid RPF7 entry count: $entryCount")
            }
            if (namesLength < 0 || namesLength > source.size) {
                throw RpfException("Invalid RPF7 name table length: $namesLength")
            }
            val entriesLength = entryCount * 16
            if (16 + entriesLength + namesLength > source.size) {
                throw RpfException("RPF7 table of contents runs past the end of the archive.")
            }

            val entries = ByteArray(entriesLength.toInt())
            val names = ByteArray(namesLength.toInt())
            source.readAt(16, entries, 0, entries.size)
            source.readAt(16 + entriesLength, names, 0, names.size)

            when (encryption) {
                RpfEncryption.NONE, RpfEncryption.OPEN -> Unit
                RpfEncryption.AES -> {
                    val key = keys.requireAes()
                    dev.dvnvdx.androidiv.core.rpf.crypto.AesCipher.decrypt(entries, key)
                    dev.dvnvdx.androidiv.core.rpf.crypto.AesCipher.decrypt(names, key)
                }
                RpfEncryption.NG -> {
                    val archiveSize = source.size
                    if (archiveSize > 0xFFFF_FFFFL) {
                        throw RpfException("NG archives larger than 4 GiB are not supported.")
                    }
                    keys.decryptNg(entries, name, archiveSize)
                    keys.decryptNg(names, name, archiveSize)
                }
            }

            val rawEntries = Array(entryCount.toInt()) { index ->
                val offset = index * 16
                RawEntry(
                    words = intArrayOf(
                        readIntLe(entries, offset),
                        readIntLe(entries, offset + 4),
                        readIntLe(entries, offset + 8),
                        readIntLe(entries, offset + 12),
                    ),
                )
            }

            val nodes = arrayOfNulls<RpfNode>(entryCount.toInt())
            val root = RpfDir("")
            nodes[0] = root
            val queue = ArrayDeque<Pair<Int, RpfDir>>()
            queue.add(0 to root)

            while (queue.isNotEmpty()) {
                val (index, directory) = queue.removeFirst()
                val raw = rawEntries[index]
                if (raw.second != DIRECTORY_IDENT) {
                    throw RpfException("Entry $index is not a directory.")
                }
                val firstChild = raw.words[2].toLong() and 0xFFFF_FFFFL
                val childCount = raw.words[3].toLong() and 0xFFFF_FFFFL
                if (firstChild + childCount > entryCount) {
                    throw RpfException("Directory entry $index has children outside the entry table.")
                }
                for (childIndex in firstChild until firstChild + childCount) {
                    val child = nodes[childIndex.toInt()]
                    if (child != null) {
                        throw RpfException("RPF7 directory ranges overlap at entry $childIndex.")
                    }
                    val childRaw = rawEntries[childIndex.toInt()]
                    val entryName = readName(names, nameOffsetOf(childRaw))
                    val node = parseEntry(childRaw, entryName, source, encryption)
                    node.parent = directory
                    directory.children.add(node)
                    nodes[childIndex.toInt()] = node
                    if (node is RpfDir) {
                        queue.add(childIndex.toInt() to node)
                    }
                }
            }

            val missing = nodes.count { it == null }
            if (missing > 0) {
                throw RpfException("$missing RPF7 entries are not reachable from the root directory.")
            }

            return RpfArchive(name, encryption, root, source, keys, source.size)
        }

        fun createEmpty(name: String, keys: RpfKeys = RpfKeys.NONE): RpfArchive =
            RpfArchive(name, RpfEncryption.OPEN, RpfDir(""), null, keys, 0)

        private fun parseEntry(
            raw: RawEntry,
            name: String,
            source: RpfSource,
            archiveEncryption: RpfEncryption,
        ): RpfNode {
            val second = raw.words[1]
            return when {
                second == DIRECTORY_IDENT -> RpfDir(name)

                (second and Int.MIN_VALUE) == 0 -> {
                    val packed = (raw.words[0].toLong() and 0xFFFF_FFFFL) or
                        ((raw.words[1].toLong() and 0xFFFF_FFFFL) shl 32)
                    val storedSize = (packed ushr 16) and 0xFF_FFFFL
                    val blocks = (packed ushr 40) and 0xFF_FFFFL
                    val uncompressedSize = raw.words[2].toLong() and 0xFFFF_FFFFL
                    val encryptionType = raw.words[3]
                    val onDiskSize = if (storedSize == 0L) uncompressedSize else storedSize
                    val offset = blocks * 512L
                    checkDataRange(source, offset, onDiskSize, name)
                    RpfBinaryFile(
                        name = name,
                        payload = SlicePayload(source, offset, onDiskSize),
                        uncompressedSize = uncompressedSize,
                        storedSize = storedSize,
                        encryptionType = encryptionType,
                        originalEncrypted = encryptionType == 1,
                        storeUncompressed = storedSize == 0L,
                    )
                }

                else -> {
                    val packed = (raw.words[0].toLong() and 0xFFFF_FFFFL) or
                        ((raw.words[1].toLong() and 0xFFFF_FFFFL) shl 32)
                    var onDiskSize = (packed ushr 16) and 0xFF_FFFFL
                    val blocks = (packed ushr 40) and 0xFF_FFFFL and 0x7F_FFFFL
                    val offset = blocks * 512L
                    if (onDiskSize == 0xFF_FFFFL) {
                        val sizeBytes = ByteArray(16)
                        checkDataRange(source, offset, 16, name)
                        source.readAt(offset, sizeBytes, 0, 16)
                        onDiskSize = ((sizeBytes[7].toLong() and 0xFF)) or
                            ((sizeBytes[14].toLong() and 0xFF) shl 8) or
                            ((sizeBytes[5].toLong() and 0xFF) shl 16) or
                            ((sizeBytes[2].toLong() and 0xFF) shl 24)
                    }
                    checkDataRange(source, offset, onDiskSize, name)
                    RpfResourceFile(
                        name = name,
                        payload = SlicePayload(source, offset, onDiskSize),
                        onDiskSize = onDiskSize,
                        systemFlags = raw.words[2].toLong() and 0xFFFF_FFFFL,
                        graphicsFlags = raw.words[3].toLong() and 0xFFFF_FFFFL,
                        // Resource entries have no encryption flag. CodeWalker's heuristic, which
                        // matches retail data, is that only script resources are encrypted.
                        originalEncrypted = (archiveEncryption == RpfEncryption.AES ||
                            archiveEncryption == RpfEncryption.NG) &&
                            name.endsWith(".ysc", ignoreCase = true),
                    )
                }
            }
        }

        private fun nameOffsetOf(raw: RawEntry): Long {
            // Directory names use the full u32; file entries pack the name offset into 16 bits.
            return if (raw.second == DIRECTORY_IDENT) {
                raw.words[0].toLong() and 0xFFFF_FFFFL
            } else {
                raw.words[0].toLong() and 0xFFFFL
            }
        }

        private fun checkDataRange(source: RpfSource, offset: Long, length: Long, name: String) {
            if (offset < 0 || length < 0 || offset + length > source.size) {
                throw RpfException("Entry '$name' points outside the archive.")
            }
        }

        private fun readName(names: ByteArray, offset: Long): String {
            if (offset < 0 || offset >= names.size) {
                throw RpfException("RPF7 name offset $offset is outside the name table.")
            }
            var end = offset.toInt()
            val limit = minOf(names.size, end + MAX_NAME_BYTES)
            while (end < limit && names[end].toInt() != 0) end++
            return String(names, offset.toInt(), end - offset.toInt(), Charsets.ISO_8859_1)
        }

        private fun readIntLe(bytes: ByteArray, offset: Int): Int =
            (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 3].toInt() and 0xFF) shl 24)

        private fun aesTransform(key: ByteArray): BlockTransform {
            val cipher = Cipher.getInstance("AES/ECB/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
            val output = ByteArray(16)
            return BlockTransform { block, offset ->
                val n = cipher.update(block, offset, 16, output, 0)
                if (n != 16) throw RpfException("AES block transform returned $n bytes.")
                System.arraycopy(output, 0, block, offset, 16)
            }
        }

        private fun NgCipherDecrypt(
            block: ByteArray,
            offset: Int,
            key: IntArray,
            tables: Array<Array<IntArray>>,
        ) {
            dev.dvnvdx.androidiv.core.rpf.crypto.NgCipher.decryptBlock(block, offset, key, tables)
        }

        private class RawEntry(val words: IntArray) {
            val second: Int get() = words[1]
        }
    }
}
