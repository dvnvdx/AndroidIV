package dev.dvnvdx.androidiv.app.shizuku

import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.system.Os
import dev.dvnvdx.androidiv.ipc.IPrivilegedFileService
import java.io.File
import kotlin.system.exitProcess

/**
 * Runs inside the Shizuku user service process (uid 2000 when Shizuku was started with ADB, or
 * uid 0 when it runs as root). It only exposes plain file operations, so the game folder can live
 * anywhere shell is allowed to touch, including `Android/data`.
 */
class PrivilegedFileService : IPrivilegedFileService.Stub() {

    override fun exists(path: String): Boolean = File(path).exists()

    override fun isDirectory(path: String): Boolean = File(path).isDirectory

    override fun list(path: String): Array<String> = File(path).list() ?: emptyArray()

    override fun mkdirs(path: String) {
        File(path).mkdirs()
    }

    override fun openRead(path: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)

    override fun openWrite(path: String): ParcelFileDescriptor {
        val target = File(path)
        target.parentFile?.mkdirs()
        return ParcelFileDescriptor.open(
            target,
            ParcelFileDescriptor.MODE_CREATE or
                ParcelFileDescriptor.MODE_WRITE_ONLY or
                ParcelFileDescriptor.MODE_TRUNCATE,
        )
    }

    override fun delete(path: String) {
        File(path).deleteRecursively()
    }

    override fun rename(from: String, to: String) {
        val source = File(from)
        val target = File(to)
        target.parentFile?.mkdirs()
        // POSIX rename replaces an existing target atomically, so the original archive is only
        // swapped after the staged copy is complete. Do not delete the target first.
        if (!source.renameTo(target)) {
            throw RemoteException("Could not move '$from' to '$to'.")
        }
    }

    override fun length(path: String): Long = File(path).length()

    override fun canonicalPath(path: String): String = try {
        File(path).canonicalPath
    } catch (_: Throwable) {
        File(path).absolutePath
    }

    override fun describe(): String = "uid=${Os.getuid()} pid=${Os.getpid()}"

    override fun destroy() {
        exitProcess(0)
    }
}
