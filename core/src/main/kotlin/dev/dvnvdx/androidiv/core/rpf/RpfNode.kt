package dev.dvnvdx.androidiv.core.rpf

import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

/** Logical contents of a file entry. */
sealed interface Payload {
    val size: Long
    fun open(): InputStream
}

class BytesPayload(val bytes: ByteArray) : Payload {
    override val size: Long get() = bytes.size.toLong()
    override fun open(): InputStream = ByteArrayInputStream(bytes)
}

class FilePayload(val file: File) : Payload {
    override val size: Long get() = file.length()
    override fun open(): InputStream = file.inputStream()
}

/** A slice of the archive this entry was read from. */
class SlicePayload(
    private val source: RpfSource,
    val offset: Long,
    override val size: Long,
) : Payload {
    override fun open(): InputStream = source.openRange(offset, size)
}

sealed class RpfNode(open var name: String) {
    var parent: RpfDir? = null
}

class RpfDir(name: String) : RpfNode(name) {
    val children = mutableListOf<RpfNode>()

    val files: List<RpfFile> get() = children.filterIsInstance<RpfFile>()
    val directories: List<RpfDir> get() = children.filterIsInstance<RpfDir>()

    fun findChild(name: String): RpfNode? =
        children.firstOrNull { it.name.equals(name, ignoreCase = true) }

    fun findDir(name: String): RpfDir? = findChild(name) as? RpfDir

    fun findFile(name: String): RpfFile? = findChild(name) as? RpfFile

    fun removeChild(name: String): Boolean =
        children.removeAll { it.name.equals(name, ignoreCase = true) }

    fun getOrCreateDir(parts: List<String>): RpfDir {
        var current = this
        for (part in parts) {
            if (part.isEmpty()) continue
            val existing = current.findChild(part)
            current = when (existing) {
                null -> RpfDir(part).also { it.parent = current; current.children.add(it) }
                is RpfDir -> existing
                else -> throw RpfException("Cannot create directory '$part': a file with that name exists.")
            }
        }
        return current
    }

    fun remove(path: String): Boolean {
        val parts = path.split('/', '\\').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return false
        var current = this
        for (part in parts.dropLast(1)) {
            current = current.findDir(part) ?: return false
        }
        return current.removeChild(parts.last())
    }

    fun find(path: String): RpfNode? {
        var current: RpfNode = this
        for (part in path.split('/', '\\').filter { it.isNotEmpty() }) {
            current = (current as? RpfDir)?.findChild(part) ?: return null
        }
        return current
    }
}

sealed class RpfFile(name: String) : RpfNode(name) {
    abstract var payload: Payload
    abstract var originalEncrypted: Boolean
}

/**
 * A plain file entry (including nested `.rpf` archives).
 *
 * [storedSize] is the on-disk length: > 0 means the stored bytes are deflated, 0 means the stored
 * bytes are already the logical file. `-1` marks a new file whose encoding the writer decides.
 */
class RpfBinaryFile(
    name: String,
    override var payload: Payload,
    var uncompressedSize: Long,
    var storedSize: Long,
    var encryptionType: Int,
    override var originalEncrypted: Boolean,
    var storeUncompressed: Boolean,
) : RpfFile(name)

/**
 * A resource file entry. [payload] is the OpenIV-compatible blob: the 16-byte `RSC7` header
 * followed by a raw-deflated resource payload.
 */
class RpfResourceFile(
    name: String,
    override var payload: Payload,
    var onDiskSize: Long,
    val systemFlags: Long,
    val graphicsFlags: Long,
    override var originalEncrypted: Boolean,
) : RpfFile(name)
