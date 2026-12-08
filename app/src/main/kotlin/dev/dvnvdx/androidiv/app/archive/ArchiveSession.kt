package dev.dvnvdx.androidiv.app.archive

import dev.dvnvdx.androidiv.core.rpf.RpfArchive
import dev.dvnvdx.androidiv.core.rpf.RpfBinaryFile
import dev.dvnvdx.androidiv.core.rpf.RpfDir
import dev.dvnvdx.androidiv.core.rpf.RpfEncryption
import dev.dvnvdx.androidiv.core.rpf.RpfFileFactory
import dev.dvnvdx.androidiv.core.rpf.RpfKeys
import dev.dvnvdx.androidiv.core.rpf.RpfResourceFile
import dev.dvnvdx.androidiv.core.rpf.RpfSource
import dev.dvnvdx.androidiv.core.rpf.RpfWriter
import dev.dvnvdx.androidiv.core.vfs.GameFileSystem
import dev.dvnvdx.androidiv.core.vfs.PathUtil
import java.io.Closeable
import java.io.File
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

data class ArchiveEntry(
    val name: String,
    val directory: Boolean,
    val size: Long,
    val detail: String,
)

/**
 * A mutable archive open in the browser. Edits build a new tree in memory; [save] writes it to a
 * temporary file, replaces the archive through [GameFileSystem], and reopens it so lazy payloads
 * never read from a file that was overwritten underneath them.
 */
class ArchiveSession private constructor(
    val path: String,
    private val fileSystem: GameFileSystem,
    private val keys: RpfKeys,
    private val tempDir: File,
    private var archive: RpfArchive,
    private var source: RpfSource?,
) : Closeable {

    var currentPath: String = ""
        private set

    var dirty: Boolean = false
        private set

    private var closed = false
    private val ownedTemps = mutableListOf<File>()

    val encryption: RpfEncryption get() = archive.encryption

    fun entries(): List<ArchiveEntry> {
        val directory = currentDir()
        return directory.children
            .sortedWith(compareBy({ it !is RpfDir }, { it.name.lowercase() }))
            .map { node ->
                when (node) {
                    is RpfDir -> ArchiveEntry(
                        name = node.name,
                        directory = true,
                        size = 0,
                        detail = "${node.children.size} items",
                    )
                    is RpfBinaryFile -> ArchiveEntry(
                        name = node.name,
                        directory = false,
                        size = node.uncompressedSize,
                        detail = if (node.storedSize > 0) "deflated" else "stored",
                    )
                    is RpfResourceFile -> ArchiveEntry(
                        name = node.name,
                        directory = false,
                        size = node.onDiskSize,
                        detail = "resource",
                    )
                    else -> ArchiveEntry(node.name, false, 0, "")
                }
            }
    }

    fun crumbs(): List<String> = PathUtil.parts(currentPath)

    fun enter(name: String) {
        val directory = currentDir().findDir(name) ?: return
        currentPath = if (currentPath.isEmpty()) directory.name else "$currentPath/${directory.name}"
    }

    fun up(): Boolean {
        if (currentPath.isEmpty()) return false
        currentPath = PathUtil.parent(currentPath)
        return true
    }

    fun addFile(name: String, bytes: ByteArray) {
        replaceEntry(name, RpfFileFactory.fromBytes(name, bytes))
    }

    /**
     * Adds a file from disk. When [takeOwnership] is true the session deletes [file] on save or
     * close, which avoids copying large imports twice.
     */
    fun addFile(name: String, file: File, takeOwnership: Boolean = false) {
        val entry = RpfFileFactory.fromFile(name, file)
        if (takeOwnership) ownedTemps += file
        replaceEntry(name, entry)
    }

    private fun replaceEntry(name: String, entry: dev.dvnvdx.androidiv.core.rpf.RpfFile) {
        val directory = currentDir()
        directory.removeChild(name)
        entry.parent = directory
        directory.children.add(entry)
        dirty = true
    }

    fun delete(name: String) {
        if (currentDir().removeChild(name)) dirty = true
    }

    fun extract(name: String, output: OutputStream) {
        val file = currentDir().findFile(name)
            ?: throw IllegalArgumentException("$name is not a file.")
        archive.readFile(file).use { input -> input.copyTo(output, 64 * 1024) }
    }

    fun save() {
        if (!dirty) return
        val temp = File.createTempFile("androidiv-archive-", ".rpf", tempDir)
        // Stage next to the archive so the final step is a rename. The original stays intact
        // until the new file is fully written, even if the game folder is on external storage.
        val staged = "$path.androidiv-new"
        try {
            FileChannel.open(
                temp.toPath(),
                StandardOpenOption.CREATE,
                StandardOpenOption.READ,
                StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING,
            ).use { channel ->
                RpfWriter.write(archive, channel, RpfEncryption.OPEN)
            }

            val previousPath = currentPath
            releaseSource()
            fileSystem.writeFrom(staged, temp)
            if (!fileSystem.move(staged, path)) {
                throw java.io.IOException("Could not replace ${PathUtil.fileName(path)}.")
            }
            reopen()
            currentPath = if (archive.find(previousPath) is RpfDir) previousPath else ""
            dirty = false
            clearOwnedTemps()
        } catch (t: Throwable) {
            runCatching { fileSystem.delete(staged) }
            runCatching { reopen() }
            throw t
        } finally {
            temp.delete()
        }
    }

    private fun releaseSource() {
        source?.let { runCatching { it.close() } }
        source = null
    }

    private fun reopen() {
        val newSource = fileSystem.openSource(path)
        try {
            archive = RpfArchive.open(newSource, keys, PathUtil.fileName(path))
            source = newSource
        } catch (t: Throwable) {
            newSource.close()
            throw t
        }
    }

    private fun clearOwnedTemps() {
        ownedTemps.forEach { it.delete() }
        ownedTemps.clear()
    }

    override fun close() {
        if (closed) return
        closed = true
        releaseSource()
        clearOwnedTemps()
    }

    private fun currentDir(): RpfDir {
        val node = if (currentPath.isEmpty()) archive.root else archive.find(currentPath)
        return node as? RpfDir ?: archive.root
    }

    companion object {
        fun open(
            path: String,
            fileSystem: GameFileSystem,
            keys: RpfKeys,
            tempDir: File,
        ): ArchiveSession {
            val source = fileSystem.openSource(path)
            return try {
                val archive = RpfArchive.open(source, keys, PathUtil.fileName(path))
                ArchiveSession(path, fileSystem, keys, tempDir, archive, source)
            } catch (t: Throwable) {
                source.close()
                throw t
            }
        }
    }
}
