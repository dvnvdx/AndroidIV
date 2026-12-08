package dev.dvnvdx.androidiv.app.shizuku

import android.os.ParcelFileDescriptor
import android.os.RemoteException
import dev.dvnvdx.androidiv.core.rpf.RpfSource
import dev.dvnvdx.androidiv.core.vfs.GameFileSystem
import dev.dvnvdx.androidiv.core.vfs.PathUtil
import dev.dvnvdx.androidiv.ipc.IPrivilegedFileService
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * [GameFileSystem] backed by the Shizuku user service. Paths are relative to [root], which is an
 * absolute path such as `/storage/emulated/0/Android/data/...`.
 */
class ShizukuFileSystem(
    private val root: String,
    private val controller: ShizukuController,
) : GameFileSystem {

    private fun service(): IPrivilegedFileService =
        controller.service ?: throw IOException(
            "Shizuku is not connected. Grant permission and start the privileged service.",
        )

    private fun absolute(path: String): String {
        val normalizedRoot = PathUtil.normalize(root)
        val normalized = PathUtil.normalize(path)
        return when {
            normalized.isEmpty() -> normalizedRoot
            normalizedRoot.isEmpty() -> "/$normalized"
            else -> "$normalizedRoot/$normalized"
        }
    }

    private inline fun <T> call(block: (IPrivilegedFileService) -> T): T = try {
        block(service())
    } catch (t: RemoteException) {
        throw IOException(t.message ?: "Shizuku file operation failed.", t)
    }

    override fun exists(path: String): Boolean = call { it.exists(absolute(path)) }

    override fun isDirectory(path: String): Boolean = call { it.isDirectory(absolute(path)) }

    override fun list(path: String): List<String> = call { it.list(absolute(path)) }.toList()

    override fun mkdirs(path: String) {
        call { it.mkdirs(absolute(path)) }
    }

    override fun read(path: String): InputStream = call {
        ParcelFileDescriptor.AutoCloseInputStream(it.openRead(absolute(path)))
    }

    override fun write(path: String, data: ByteArray) {
        call {
            ParcelFileDescriptor.AutoCloseOutputStream(it.openWrite(absolute(path))).use { output ->
                output.write(data)
            }
        }
    }

    override fun writeFrom(path: String, source: File) {
        call {
            ParcelFileDescriptor.AutoCloseOutputStream(it.openWrite(absolute(path))).use { output ->
                source.inputStream().use { input -> input.copyTo(output, 64 * 1024) }
            }
        }
    }

    override fun copyTo(path: String, destination: File) {
        destination.parentFile?.mkdirs()
        read(path).use { input ->
            destination.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
        }
    }

    override fun delete(path: String): Boolean {
        val target = absolute(path)
        if (!call { it.exists(target) }) return false
        call { it.delete(target) }
        return !call { it.exists(target) }
    }

    override fun move(from: String, to: String): Boolean {
        val source = absolute(from)
        val target = absolute(to)
        return try {
            call { it.rename(source, target) }
            true
        } catch (_: IOException) {
            false
        }
    }

    override fun length(path: String): Long = call { it.length(absolute(path)) }

    override fun openSource(path: String): RpfSource =
        PfdRpfSource(call { it.openRead(absolute(path)) })
}
