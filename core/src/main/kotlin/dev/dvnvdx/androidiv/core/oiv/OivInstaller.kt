package dev.dvnvdx.androidiv.core.oiv

import dev.dvnvdx.androidiv.core.rpf.ChannelRpfSource
import dev.dvnvdx.androidiv.core.rpf.RpfArchive
import dev.dvnvdx.androidiv.core.rpf.RpfEncryption
import dev.dvnvdx.androidiv.core.rpf.RpfFileFactory
import dev.dvnvdx.androidiv.core.rpf.RpfKeys
import dev.dvnvdx.androidiv.core.rpf.RpfWriter
import dev.dvnvdx.androidiv.core.vfs.GameFileSystem
import dev.dvnvdx.androidiv.core.vfs.PathUtil
import java.io.Closeable
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

data class InstallOptions(
    /** Write loose files and edited archives under `mods/`, copying a base archive on first edit. */
    val useModsFolder: Boolean = true,
    /** Parse and apply everything in memory without writing to the game folder. */
    val dryRun: Boolean = false,
)

data class InstallOperation(
    val kind: String,
    val path: String,
    val detail: String = "",
)

class InstallReport internal constructor() {
    val operations = mutableListOf<InstallOperation>()
    val warnings = mutableListOf<String>()
}

/**
 * Applies an OpenIV package to a game folder. Loose files and nested RPF archives are supported;
 * PSO/META edits are reported as unsupported rather than silently skipped.
 */
class OivInstaller(
    private val fs: GameFileSystem,
    private val keys: RpfKeys,
    private val tempDir: File,
    private val options: InstallOptions = InstallOptions(),
    private val onOperation: (InstallOperation) -> Unit = {},
) {
    private lateinit var report: InstallReport
    private lateinit var packageFile: OivPackage

    fun install(packageFile: OivPackage): InstallReport {
        if (packageFile.target != "Five") {
            throw OivException(
                "AndroidIV currently supports GTA V packages (target \"Five\"). " +
                    "This package targets \"${packageFile.target}\".",
            )
        }
        tempDir.mkdirs()
        this.packageFile = packageFile
        report = InstallReport()
        val root = RootTree()
        applyNodes(packageFile.content, root)
        return report
    }

    private fun applyNodes(nodes: List<OivNode>, tree: FileTree) {
        for (node in nodes) {
            when (node) {
                is OivAdd -> {
                    val data = packageFile.readSource(node.source)
                    tree.write(node.target, data)
                    log("add", node.target, "${data.size} bytes from ${node.source}")
                }

                is OivDelete -> {
                    val removed = tree.delete(node.target)
                    log(
                        "delete",
                        node.target,
                        if (removed) "" else "not present in the target tree",
                    )
                    if (!removed && options.useModsFolder) {
                        report.warnings += "delete: ${node.target} was not present in the mods tree"
                    }
                }

                is OivArchive -> {
                    if (!node.type.equals("RPF7", ignoreCase = true)) {
                        throw OivException(
                            "Archive type ${node.type} is not supported yet (only RPF7).",
                        )
                    }
                    val archive = openArchive(node.path, tree, node.createIfNotExist)
                    try {
                        log("archive", node.path, "editing RPF7")
                        applyNodes(node.children, archive)
                        archive.flush()
                    } finally {
                        archive.close()
                    }
                }

                is OivText -> {
                    val existing = tree.read(node.path)
                    if (existing == null && !node.createIfNotExist) {
                        throw OivException("Text file not found: ${node.path}")
                    }
                    val (edited, warnings) = TextEditor.apply(existing ?: ByteArray(0), node.commands)
                    tree.write(node.path, edited)
                    report.warnings += warnings.map { "${node.path}: $it" }
                    log("text", node.path, "${node.commands.size} command(s)")
                }

                is OivXml -> {
                    val existing = tree.read(node.path)
                        ?: throw OivException("XML file not found: ${node.path}")
                    val (edited, warnings) = XmlEditor.apply(existing, node.commands)
                    tree.write(node.path, edited)
                    report.warnings += warnings.map { "${node.path}: $it" }
                    log("xml", node.path, "${node.commands.size} command(s)")
                }

                is OivPso -> throw OivException(
                    "PSO/META editing is not supported yet: ${node.path}",
                )

                is OivDefragmentation -> log(
                    "defragment",
                    node.archive,
                    "archives are rebuilt compactly; nothing else to do",
                )
            }
        }
    }

    private fun log(kind: String, path: String, detail: String) {
        val operation = InstallOperation(kind, PathUtil.normalize(path), detail)
        report.operations += operation
        onOperation(operation)
    }

    private interface FileTree {
        fun exists(path: String): Boolean
        fun read(path: String): ByteArray?
        fun write(path: String, data: ByteArray)
        fun delete(path: String): Boolean
        fun copyTo(path: String, destination: File): Boolean
        fun copyFrom(path: String, source: File)
    }

    private inner class RootTree : FileTree {
        private fun readPath(path: String): String {
            val normalized = PathUtil.normalize(path)
            return if (options.useModsFolder && fs.exists("mods/$normalized")) {
                "mods/$normalized"
            } else {
                normalized
            }
        }

        private fun writePath(path: String): String {
            val normalized = PathUtil.normalize(path)
            return if (options.useModsFolder) "mods/$normalized" else normalized
        }

        override fun exists(path: String): Boolean = fs.exists(readPath(path))

        override fun read(path: String): ByteArray? {
            val physical = readPath(path)
            if (!fs.exists(physical)) return null
            return fs.read(physical).use { it.readBytes() }
        }

        override fun write(path: String, data: ByteArray) {
            if (options.dryRun) return
            fs.write(writePath(path), data)
        }

        override fun delete(path: String): Boolean {
            if (options.dryRun) return true
            val physical = writePath(path)
            return if (fs.exists(physical)) fs.delete(physical) else false
        }

        override fun copyTo(path: String, destination: File): Boolean {
            val physical = readPath(path)
            if (!fs.exists(physical)) return false
            fs.copyTo(physical, destination)
            return true
        }

        override fun copyFrom(path: String, source: File) {
            if (options.dryRun) return
            val target = writePath(path)
            // Stage next to the destination and rename, so a failed write never truncates an
            // existing archive. This matters when the mods folder is disabled.
            val staged = "$target.androidiv-new"
            try {
                fs.writeFrom(staged, source)
                if (!fs.move(staged, target)) {
                    throw OivException("Could not replace $target.")
                }
            } catch (t: Throwable) {
                runCatching { fs.delete(staged) }
                throw t
            }
        }
    }

    private inner class ArchiveTree(
        private val path: String,
        private val parent: FileTree,
        private val archive: RpfArchive,
    ) : FileTree, Closeable {

        override fun exists(path: String): Boolean = archive.find(path) != null

        override fun read(path: String): ByteArray? {
            val file = archive.findFile(path) ?: return null
            return archive.extractBytes(file)
        }

        override fun write(path: String, data: ByteArray) {
            val normalized = PathUtil.normalize(path)
            val parts = PathUtil.parts(normalized)
            if (parts.isEmpty()) throw OivException("Cannot write to the archive root.")
            val directory = archive.root.getOrCreateDir(parts.dropLast(1))
            val name = parts.last()
            directory.removeChild(name)
            val file = RpfFileFactory.fromBytes(name, data)
            file.parent = directory
            directory.children.add(file)
        }

        override fun delete(path: String): Boolean = archive.root.remove(path)

        override fun copyTo(path: String, destination: File): Boolean {
            val file = archive.findFile(path) ?: return false
            archive.copyFileTo(file, destination)
            return true
        }

        override fun copyFrom(path: String, source: File) {
            val name = PathUtil.fileName(path)
            val normalized = PathUtil.normalize(path)
            val parts = PathUtil.parts(normalized)
            if (parts.isEmpty()) throw OivException("Cannot write to the archive root.")
            val directory = archive.root.getOrCreateDir(parts.dropLast(1))
            directory.removeChild(name)

            // The caller may delete `source` as soon as flush() returns, so take ownership of a
            // copy. Large nested archives stay on disk rather than being read into memory.
            val owned = File.createTempFile("androidiv-rpf-owned-", ".rpf", tempDir)
            source.inputStream().use { input ->
                owned.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
            }
            ownedTemps += owned

            val file = RpfFileFactory.fromFile(name, owned)
            file.parent = directory
            directory.children.add(file)
        }

        fun flush() {
            if (options.dryRun) return
            val tempOut = File.createTempFile("androidiv-rpf-out-", ".rpf", tempDir)
            try {
                FileChannel.open(
                    tempOut.toPath(),
                    StandardOpenOption.CREATE,
                    StandardOpenOption.READ,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                ).use { channel ->
                    RpfWriter.write(archive, channel, RpfEncryption.OPEN)
                }
                parent.copyFrom(path, tempOut)
            } finally {
                tempOut.delete()
            }
        }

        override fun close() {
            try {
                archive.close()
            } finally {
                tempIn?.delete()
                ownedTemps.forEach { it.delete() }
                ownedTemps.clear()
            }
        }

        var tempIn: File? = null
        private val ownedTemps = mutableListOf<File>()
    }

    private fun openArchive(path: String, parent: FileTree, createIfNotExist: Boolean): ArchiveTree {
        val normalized = PathUtil.normalize(path)
        val tempIn = File.createTempFile("androidiv-rpf-in-", ".rpf", tempDir)
        val exists = parent.copyTo(normalized, tempIn)
        if (!exists) {
            tempIn.delete()
            if (!createIfNotExist) {
                throw OivException("Archive not found: $normalized")
            }
            val empty = RpfArchive.createEmpty(PathUtil.fileName(normalized), keys)
            return ArchiveTree(normalized, parent, empty)
        }
        return try {
            val channel = FileChannel.open(tempIn.toPath(), StandardOpenOption.READ)
            val source = ChannelRpfSource(channel)
            try {
                val archive = RpfArchive.open(source, keys, PathUtil.fileName(normalized))
                val tree = ArchiveTree(normalized, parent, archive)
                tree.tempIn = tempIn
                tree
            } catch (exception: Throwable) {
                source.close()
                throw exception
            }
        } catch (exception: Throwable) {
            tempIn.delete()
            throw exception
        }
    }
}
