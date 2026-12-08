package dev.dvnvdx.androidiv.core.rpf

import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Creates the right entry type for a file added to an archive:
 * - files starting with an `RSC7` header are resource entries;
 * - nested `.rpf` archives and `.awc` wave packs are stored without recompression;
 * - everything else is a binary file that the writer may deflate.
 */
object RpfFileFactory {
    private const val RSC7 = 0x37435352

    fun fromBytes(name: String, bytes: ByteArray): RpfFile {
        if (bytes.size >= 16 && readIntLe(bytes, 0) == RSC7) {
            val systemFlags = readIntLe(bytes, 8).toLong() and 0xFFFF_FFFFL
            val graphicsFlags = readIntLe(bytes, 12).toLong() and 0xFFFF_FFFFL
            return RpfResourceFile(
                name = name,
                payload = BytesPayload(bytes),
                onDiskSize = bytes.size.toLong(),
                systemFlags = systemFlags,
                graphicsFlags = graphicsFlags,
                originalEncrypted = false,
            )
        }
        val storeUncompressed = name.endsWith(".rpf", ignoreCase = true) ||
            name.endsWith(".awc", ignoreCase = true)
        return RpfBinaryFile(
            name = name,
            payload = BytesPayload(bytes),
            uncompressedSize = bytes.size.toLong(),
            storedSize = if (storeUncompressed) 0 else -1,
            encryptionType = 0,
            originalEncrypted = false,
            storeUncompressed = storeUncompressed,
        )
    }

    fun fromFile(name: String, file: File): RpfFile {
        val storeUncompressed = name.endsWith(".rpf", ignoreCase = true) ||
            name.endsWith(".awc", ignoreCase = true)
        val header = ByteArray(16)
        val read = file.inputStream().use { input -> input.read(header) }
        if (read == 16 && readIntLe(header, 0) == RSC7) {
            return RpfResourceFile(
                name = name,
                payload = FilePayload(file),
                onDiskSize = file.length(),
                systemFlags = readIntLe(header, 8).toLong() and 0xFFFF_FFFFL,
                graphicsFlags = readIntLe(header, 12).toLong() and 0xFFFF_FFFFL,
                originalEncrypted = false,
            )
        }
        return RpfBinaryFile(
            name = name,
            payload = FilePayload(file),
            uncompressedSize = file.length(),
            storedSize = if (storeUncompressed) 0 else -1,
            encryptionType = 0,
            originalEncrypted = false,
            storeUncompressed = storeUncompressed,
        )
    }

    private fun readIntLe(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
}

/** Writes a mutable RPF tree. New archives are always written as OPEN unless AES is requested. */
object RpfWriter {
    private const val BLOCK = 512L
    private const val MAGIC = 0x52504637
    private const val DIRECTORY_IDENT = 0x7FFFFF00
    private const val RESOURCE_FLAG = 0x800000
    private const val SIZE_SENTINEL = 0xFF_FFFFL
    private const val BUFFER_SIZE = 64 * 1024
    private const val MAX_COMPRESS_BYTES = 32L * 1024 * 1024

    fun write(
        archive: RpfArchive,
        output: FileChannel,
        targetEncryption: RpfEncryption = RpfEncryption.OPEN,
    ) {
        when (targetEncryption) {
            RpfEncryption.NONE, RpfEncryption.OPEN, RpfEncryption.AES -> Unit
            RpfEncryption.NG -> throw RpfKeyException(
                "NG encryption cannot be written: the encrypt tables are not available. " +
                    "AndroidIV writes OPEN archives, which OpenIV/OpenRPF load.",
            )
        }
        val channel = ChannelOutputStream(output)
        val flat = flatten(archive.root)
        val (names, nameOffsets) = buildNames(flat)
        val headerBlocks = blockCount(16L + flat.size * 16L + names.size)
        val dataStart = headerBlocks * BLOCK

        channel.position = 0
        channel.writeZeros(dataStart)

        val records = Array(flat.size) { ByteArray(16) }
        var position = dataStart

        for ((index, node) in flat.withIndex()) {
            if (node is RpfDir) continue
            val file = node as RpfFile
            val block = position / BLOCK
            if (block > 0xFF_FFFFL) {
                throw RpfException("File '${file.name}' would start beyond the 8 GiB RPF limit.")
            }
            val encoded = when (file) {
                is RpfBinaryFile -> writeBinary(archive, file, channel)
                is RpfResourceFile -> writeResource(archive, file, channel)
            }
            val onDisk = encoded.onDiskSize
            val padded = position + onDisk
            val aligned = ((padded + BLOCK - 1) / BLOCK) * BLOCK
            channel.writeZeros(aligned - padded)
            position = aligned

            when (file) {
                is RpfBinaryFile -> {
                    val storedField = if (encoded.storedCompressed) encoded.onDiskSize else 0L
                    if (storedField > 0xFF_FFFFL) {
                        throw RpfException("Compressed file '${file.name}' is larger than 16 MiB.")
                    }
                    writeNameOffset(records[index], nameOffsets[index])
                    writeU24(records[index], 2, storedField)
                    writeU24(records[index], 5, block)
                    writeU32(records[index], 8, encoded.uncompressedSize)
                    writeU32(records[index], 12, if (encoded.encrypted) 1L else 0L)
                }
                is RpfResourceFile -> {
                    val sizeField = if (encoded.onDiskSize >= SIZE_SENTINEL) SIZE_SENTINEL else encoded.onDiskSize
                    writeNameOffset(records[index], nameOffsets[index])
                    writeU24(records[index], 2, sizeField)
                    writeU24(records[index], 5, block or RESOURCE_FLAG.toLong())
                    writeU32(records[index], 8, file.systemFlags)
                    writeU32(records[index], 12, file.graphicsFlags)
                }
            }
        }

        // Directory records can be filled once the flat layout is known.
        val dirInfo = directoryInfo(archive.root)
        for ((index, node) in flat.withIndex()) {
            if (node !is RpfDir) continue
            val info = dirInfo[node] ?: throw RpfException("Directory layout was not computed.")
            writeU32(records[index], 0, nameOffsets[index].toLong())
            writeU32(records[index], 4, DIRECTORY_IDENT.toLong() and 0xFFFF_FFFFL)
            writeU32(records[index], 8, info[0].toLong())
            writeU32(records[index], 12, info[1].toLong())
        }

        val entriesData = ByteArray(flat.size * 16)
        for (i in records.indices) {
            System.arraycopy(records[i], 0, entriesData, i * 16, 16)
        }
        val namesData = names.copyOf()
        when (targetEncryption) {
            RpfEncryption.AES -> {
                archive.keys.encryptAes(entriesData)
                archive.keys.encryptAes(namesData)
            }
            else -> Unit
        }

        val header = ByteArray(16)
        writeU32(header, 0, MAGIC.toLong() and 0xFFFF_FFFFL)
        writeU32(header, 4, flat.size.toLong())
        writeU32(header, 8, namesData.size.toLong())
        writeU32(header, 12, targetEncryption.word.toLong() and 0xFFFF_FFFFL)

        channel.position = 0
        channel.write(header, 0, header.size)
        channel.write(entriesData, 0, entriesData.size)
        channel.write(namesData, 0, namesData.size)
        channel.flush()
        if (output.size() > position) {
            output.truncate(position)
        }
    }

    private class Encoded(
        val onDiskSize: Long,
        val uncompressedSize: Long,
        val storedCompressed: Boolean,
        val encrypted: Boolean,
    )

    private fun writeBinary(
        archive: RpfArchive,
        file: RpfBinaryFile,
        out: ChannelOutputStream,
    ): Encoded {
        if (file.storedSize >= 0) {
            // Existing entry: copy its on-disk bytes, decrypting only if the source archive used
            // a cipher. The rebuilt archive is OPEN, so entry data must be stored in the clear.
            val diskLength = if (file.storedSize == 0L) file.uncompressedSize else file.storedSize
            if (file.originalEncrypted) {
                archive.openRaw(file).use { input ->
                    copy(input, out, diskLength)
                }
            } else {
                file.payload.open().use { input ->
                    copy(input, out, diskLength)
                }
            }
            return Encoded(
                onDiskSize = diskLength,
                uncompressedSize = file.uncompressedSize,
                storedCompressed = file.storedSize > 0,
                encrypted = false,
            )
        }

        // New entry.
        val size = file.payload.size
        if (file.storeUncompressed ||
            size > MAX_COMPRESS_BYTES ||
            file.name.endsWith(".rpf", true) ||
            file.name.endsWith(".awc", true)
        ) {
            val length = file.payload.open().use { input -> copy(input, out, size) }
            return Encoded(length, length, storedCompressed = false, encrypted = false)
        }
        val original = file.payload.open().use { it.readBytes() }
        val compressed = Deflate.compress(original)
        return if (compressed.size in 1..0xFF_FFFF && compressed.size < original.size) {
            out.write(compressed, 0, compressed.size)
            Encoded(compressed.size.toLong(), original.size.toLong(), storedCompressed = true, encrypted = false)
        } else {
            out.write(original, 0, original.size)
            Encoded(original.size.toLong(), original.size.toLong(), storedCompressed = false, encrypted = false)
        }
    }

    private fun writeResource(
        archive: RpfArchive,
        file: RpfResourceFile,
        out: ChannelOutputStream,
    ): Encoded {
        val stream = if (file.originalEncrypted) archive.openRaw(file) else file.payload.open()
        stream.use { input ->
            val header = ByteArray(16)
            var read = 0
            while (read < 16) {
                val n = input.read(header, read, 16 - read)
                if (n < 0) break
                read += n
            }
            if (read < 16) throw RpfException("Resource '${file.name}' is shorter than its RSC7 header.")
            if (file.onDiskSize >= SIZE_SENTINEL) {
                header[7] = (file.onDiskSize ushr 0).toByte()
                header[14] = (file.onDiskSize ushr 8).toByte()
                header[5] = (file.onDiskSize ushr 16).toByte()
                header[2] = (file.onDiskSize ushr 24).toByte()
            }
            out.write(header, 0, 16)
            copy(input, out, file.onDiskSize - 16)
        }
        return Encoded(
            onDiskSize = file.onDiskSize,
            uncompressedSize = 0,
            storedCompressed = true,
            encrypted = false,
        )
    }

    private class FlatDirInfo(val childStart: Int, val childCount: Int)

    private fun flatten(root: RpfDir): List<RpfNode> {
        val flat = ArrayList<RpfNode>()
        flat.add(root)
        fun visit(dir: RpfDir) {
            val sorted = dir.children.sortedBy { it.name }
            for (child in sorted) {
                flat.add(child)
            }
            for (child in sorted) {
                if (child is RpfDir) visit(child)
            }
        }
        visit(root)
        return flat
    }

    private fun directoryInfo(root: RpfDir): Map<RpfDir, IntArray> {
        val result = HashMap<RpfDir, IntArray>()
        var cursor = 1
        fun visit(dir: RpfDir) {
            val sorted = dir.children.sortedBy { it.name }
            result[dir] = intArrayOf(cursor, sorted.size)
            cursor += sorted.size
            for (child in sorted) {
                if (child is RpfDir) visit(child)
            }
        }
        visit(root)
        return result
    }

    private fun buildNames(flat: List<RpfNode>): Pair<ByteArray, IntArray> {
        val offsets = IntArray(flat.size)
        val dict = HashMap<String, Int>()
        val out = java.io.ByteArrayOutputStream()
        for ((i, node) in flat.withIndex()) {
            val existing = dict[node.name]
            if (existing != null) {
                offsets[i] = existing
            } else {
                val offset = out.size()
                dict[node.name] = offset
                offsets[i] = offset
                out.write(node.name.toByteArray(Charsets.ISO_8859_1))
                out.write(0)
            }
        }
        val raw = out.toByteArray()
        val padded = raw.copyOf(((raw.size + 15) / 16) * 16)
        return padded to offsets
    }

    private fun blockCount(bytes: Long): Long = (bytes + BLOCK - 1) / BLOCK

    private fun writeNameOffset(record: ByteArray, offset: Int) {
        if (offset > 0xFFFF) {
            throw RpfException("RPF7 name table is too large (offset $offset exceeds 16 bits).")
        }
        record[0] = (offset and 0xFF).toByte()
        record[1] = ((offset ushr 8) and 0xFF).toByte()
    }

    private fun writeU24(record: ByteArray, offset: Int, value: Long) {
        record[offset] = (value and 0xFF).toByte()
        record[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        record[offset + 2] = ((value ushr 16) and 0xFF).toByte()
    }

    private fun writeU32(record: ByteArray, offset: Int, value: Long) {
        record[offset] = (value and 0xFF).toByte()
        record[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        record[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        record[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun copy(input: java.io.InputStream, out: ChannelOutputStream, expected: Long): Long {
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0L
        while (total < expected) {
            val n = input.read(buffer, 0, minOf(BUFFER_SIZE.toLong(), expected - total).toInt())
            if (n < 0) throw RpfException("Entry ended after $total of $expected bytes.")
            out.write(buffer, 0, n)
            total += n
        }
        return total
    }

    private class ChannelOutputStream(private val channel: FileChannel) : OutputStream() {
        var position: Long = 0

        override fun write(b: Int) {
            val one = byteArrayOf(b.toByte())
            write(one, 0, 1)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            val buffer = ByteBuffer.wrap(b, off, len)
            while (buffer.hasRemaining()) {
                position += channel.write(buffer, position)
            }
        }

        fun writeZeros(count: Long) {
            if (count <= 0) return
            val zeros = ByteArray(if (count < BUFFER_SIZE) count.toInt() else BUFFER_SIZE)
            var remaining = count
            while (remaining > 0) {
                val n = minOf(remaining, zeros.size.toLong()).toInt()
                write(zeros, 0, n)
                remaining -= n
            }
        }

        override fun flush() = Unit
    }
}
