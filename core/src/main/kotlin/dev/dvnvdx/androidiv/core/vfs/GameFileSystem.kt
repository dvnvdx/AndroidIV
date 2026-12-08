package dev.dvnvdx.androidiv.core.vfs

import dev.dvnvdx.androidiv.core.rpf.ChannelRpfSource
import dev.dvnvdx.androidiv.core.rpf.RpfSource
import java.io.File
import java.io.InputStream
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

/**
 * File operations against a game installation. Paths are relative to the game root and use `/`.
 * Implementations exist for plain files (JVM/SAF-copied trees) and for Shizuku-backed access.
 */
interface GameFileSystem {
    fun exists(path: String): Boolean
    fun isDirectory(path: String): Boolean
    fun list(path: String): List<String>
    fun mkdirs(path: String)
    fun read(path: String): InputStream
    fun write(path: String, data: ByteArray)
    fun writeFrom(path: String, source: File)
    fun copyTo(path: String, destination: File)
    fun delete(path: String): Boolean
    fun move(from: String, to: String): Boolean
    fun length(path: String): Long

    /** Random-access view of a file, used to open RPF archives without copying them. */
    fun openSource(path: String): RpfSource
}

class LocalFileSystem(private val root: File) : GameFileSystem {
    init {
        root.mkdirs()
    }

    private fun resolve(path: String): File {
        val normalized = PathUtil.normalize(path)
        val file = if (normalized.isEmpty()) root else File(root, normalized)
        // Refuse paths that escape the root through symlinks or unusual names.
        val canonicalRoot = root.canonicalFile
        val canonicalFile = file.canonicalFile
        if (canonicalFile != canonicalRoot && !canonicalFile.path.startsWith(canonicalRoot.path + File.separator)) {
            throw IllegalArgumentException("Path escapes the game root: $path")
        }
        return canonicalFile
    }

    override fun exists(path: String): Boolean = resolve(path).exists()
    override fun isDirectory(path: String): Boolean = resolve(path).isDirectory
    override fun list(path: String): List<String> = resolve(path).list()?.toList() ?: emptyList()
    override fun mkdirs(path: String) {
        resolve(path).mkdirs()
    }

    override fun read(path: String): InputStream = resolve(path).inputStream()

    override fun write(path: String, data: ByteArray) {
        val file = resolve(path)
        file.parentFile?.mkdirs()
        file.outputStream().use { it.write(data) }
    }

    override fun writeFrom(path: String, source: File) {
        val file = resolve(path)
        file.parentFile?.mkdirs()
        source.inputStream().use { input ->
            file.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
        }
    }

    override fun copyTo(path: String, destination: File) {
        destination.parentFile?.mkdirs()
        resolve(path).inputStream().use { input ->
            destination.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
        }
    }

    override fun delete(path: String): Boolean = resolve(path).deleteRecursively()

    override fun move(from: String, to: String): Boolean {
        val source = resolve(from)
        val target = resolve(to)
        target.parentFile?.mkdirs()
        if (source.renameTo(target)) return true
        source.inputStream().use { input ->
            target.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
        }
        return source.deleteRecursively()
    }

    override fun length(path: String): Long = resolve(path).length()

    override fun openSource(path: String): RpfSource = ChannelRpfSource(
        FileChannel.open(resolve(path).toPath(), StandardOpenOption.READ),
    )
}
