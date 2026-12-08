package dev.dvnvdx.androidiv.app.data

import android.content.Context
import android.net.Uri
import dev.dvnvdx.androidiv.core.rpf.RpfKeys
import java.io.File

data class KeyFileStatus(
    val name: String,
    val label: String,
    val hint: String,
    val present: Boolean,
    val size: Long,
)

data class KeyLoadResult(
    val keys: RpfKeys,
    val files: List<KeyFileStatus>,
    val error: String?,
)

/**
 * Stores the key material the user exported from their own game copy. AndroidIV never bundles
 * keys; the directory starts empty and stays empty until the user imports files.
 */
class KeyStoreRepository(private val context: Context) {
    val keysDir: File = File(context.filesDir, "keys").apply { mkdirs() }

    fun statuses(): List<KeyFileStatus> = FILES.map { file ->
        val target = File(keysDir, file.name)
        KeyFileStatus(
            name = file.name,
            label = file.label,
            hint = file.hint,
            present = target.isFile,
            size = if (target.isFile) target.length() else 0L,
        )
    }

    fun load(): KeyLoadResult {
        val statuses = statuses()
        if (statuses.none { it.present }) {
            return KeyLoadResult(RpfKeys.NONE, statuses, null)
        }
        return try {
            KeyLoadResult(RpfKeys.fromDirectory(keysDir), statuses, null)
        } catch (t: Throwable) {
            KeyLoadResult(RpfKeys.NONE, statuses, t.message ?: t.javaClass.simpleName)
        }
    }

    fun import(name: String, uri: Uri) {
        val expected = EXPECTED_SIZES[name] ?: throw IllegalArgumentException("Unknown key file: $name")
        val target = File(keysDir, name)
        val temp = File(keysDir, "$name.importing")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalArgumentException("The selected file cannot be read.")
            input.use { source ->
                temp.outputStream().use { output -> source.copyTo(output, 64 * 1024) }
            }
            val actual = temp.length()
            if (actual != expected.toLong()) {
                throw IllegalArgumentException(
                    "$name is $actual bytes, expected $expected. Make sure you selected the right file.",
                )
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    fun delete(name: String) {
        File(keysDir, name).delete()
    }

    private data class KeyFile(val name: String, val label: String, val hint: String)

    companion object {
        private val FILES = listOf(
            KeyFile(RpfKeys.NG_KEYS_FILE, "NG keys", "101 keys, 27,472 bytes"),
            KeyFile(RpfKeys.NG_TABLES_FILE, "NG decrypt tables", "278,528 bytes"),
            KeyFile(RpfKeys.HASH_LUT_FILE, "Name hash LUT", "256 bytes"),
            KeyFile(RpfKeys.AES_KEY_FILE, "AES key", "32 bytes, needed for AES archives"),
        )

        val EXPECTED_SIZES: Map<String, Int> = mapOf(
            RpfKeys.NG_KEYS_FILE to RpfKeys.NG_KEY_COUNT * RpfKeys.NG_KEY_BYTES,
            RpfKeys.NG_TABLES_FILE to
                RpfKeys.NG_ROUNDS * RpfKeys.NG_TABLES_PER_ROUND * RpfKeys.NG_TABLE_ENTRIES * 4,
            RpfKeys.HASH_LUT_FILE to 256,
            RpfKeys.AES_KEY_FILE to 32,
        )
    }
}
