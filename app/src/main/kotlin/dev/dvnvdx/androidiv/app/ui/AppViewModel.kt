package dev.dvnvdx.androidiv.app.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.dvnvdx.androidiv.app.AndroidIvApp
import dev.dvnvdx.androidiv.app.archive.ArchiveEntry
import dev.dvnvdx.androidiv.app.archive.ArchiveSession
import dev.dvnvdx.androidiv.app.data.KeyFileStatus
import dev.dvnvdx.androidiv.app.shizuku.ShizukuFileSystem
import dev.dvnvdx.androidiv.app.shizuku.ShizukuState
import dev.dvnvdx.androidiv.core.oiv.InstallOptions
import dev.dvnvdx.androidiv.core.oiv.InstallReport
import dev.dvnvdx.androidiv.core.oiv.OivAdd
import dev.dvnvdx.androidiv.core.oiv.OivArchive
import dev.dvnvdx.androidiv.core.oiv.OivDefragmentation
import dev.dvnvdx.androidiv.core.oiv.OivDelete
import dev.dvnvdx.androidiv.core.oiv.OivInstaller
import dev.dvnvdx.androidiv.core.oiv.OivNode
import dev.dvnvdx.androidiv.core.oiv.OivPackage
import dev.dvnvdx.androidiv.core.oiv.OivPso
import dev.dvnvdx.androidiv.core.oiv.OivText
import dev.dvnvdx.androidiv.core.oiv.OivXml
import dev.dvnvdx.androidiv.core.rpf.RpfKeys
import dev.dvnvdx.androidiv.core.vfs.GameFileSystem
import dev.dvnvdx.androidiv.core.vfs.LocalFileSystem
import dev.dvnvdx.androidiv.core.vfs.PathUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class OivPreview(
    val file: File,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val largeDescription: String?,
    val formatVersion: String,
    val target: String,
    val icon: ByteArray?,
    val addCount: Int,
    val archiveCount: Int,
    val textCount: Int,
    val xmlCount: Int,
    val deleteCount: Int,
    val defragmentationCount: Int,
    val psoCount: Int,
    val warnings: List<String>,
)

data class DirectoryItem(val name: String, val directory: Boolean)

data class DirectoryListing(val path: String, val items: List<DirectoryItem>)

data class AbsoluteListing(
    val path: String,
    val items: List<DirectoryItem>,
    val error: String?,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as AndroidIvApp).container
    private val preferences = container.preferences
    private val resolver = app.contentResolver

    val shizukuState: StateFlow<ShizukuState> = container.shizuku.state

    var gameRoot by mutableStateOf(preferences.gameRoot)
        private set
    var useModsFolder by mutableStateOf(preferences.useModsFolder)
        private set
    var themeMode by mutableStateOf(preferences.themeMode)
        private set

    var keyStatuses by mutableStateOf<List<KeyFileStatus>>(emptyList())
        private set
    var keys by mutableStateOf<RpfKeys>(RpfKeys.NONE)
        private set
    var keysError by mutableStateOf<String?>(null)
        private set

    var busy by mutableStateOf(false)
        private set
    var statusMessage by mutableStateOf<String?>(null)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    var session by mutableStateOf<ArchiveSession?>(null)
        private set
    var archiveEntries by mutableStateOf<List<ArchiveEntry>>(emptyList())
        private set
    var archivePath by mutableStateOf("")
        private set
    var archiveCrumbs by mutableStateOf<List<String>>(emptyList())
        private set
    var archiveDirty by mutableStateOf(false)
        private set

    var oiv by mutableStateOf<OivPreview?>(null)
        private set
    var oivDryRun by mutableStateOf(false)
        private set
    var oivInstalling by mutableStateOf(false)
        private set
    var oivReport by mutableStateOf<InstallReport?>(null)
        private set

    var commonArchives by mutableStateOf<List<Pair<String, Boolean>>>(emptyList())
        private set
    var gameRootStatus by mutableStateOf("Not checked")
        private set

    init {
        reloadKeys()
        refreshCommonArchives()
    }

    // ---- Settings -------------------------------------------------------------------------

    fun refreshShizuku() = container.shizuku.refresh()

    fun requestShizukuPermission() {
        if (container.shizuku.requestPermission()) {
            statusMessage = "Approve the Shizuku request to continue."
        }
    }

    fun updateGameRoot(path: String) {
        val normalized = path.trim().trimEnd('/')
        gameRoot = normalized
        preferences.gameRoot = normalized
        refreshCommonArchives()
    }

    fun updateUseModsFolder(value: Boolean) {
        useModsFolder = value
        preferences.useModsFolder = value
    }

    fun updateThemeMode(mode: String) {
        themeMode = mode
        preferences.themeMode = mode
    }

    fun dismissMessage() {
        statusMessage = null
        errorMessage = null
    }

    fun clearCache() {
        if (session != null) {
            errorMessage = "Close the open archive before clearing temporary files."
            return
        }
        container.workDir.listFiles()?.forEach { it.deleteRecursively() }
        statusMessage = "Temporary files cleared."
    }

    // ---- Keys -----------------------------------------------------------------------------

    fun reloadKeys() {
        val result = container.keys.load()
        keys = result.keys
        keyStatuses = result.files
        keysError = result.error
    }

    fun importKey(name: String, uri: Uri) {
        runTask {
            container.keys.import(name, uri)
            reloadKeys()
            statusMessage = "Imported $name."
        }
    }

    fun deleteKey(name: String) {
        container.keys.delete(name)
        reloadKeys()
        statusMessage = "Removed $name."
    }

    // ---- Common archives ------------------------------------------------------------------

    fun refreshCommonArchives() {
        launchQuietly {
            val fs = runCatching { fileSystemOrFallback() }.getOrNull()
            if (fs == null) {
                commonArchives = emptyList()
                gameRootStatus = "Set the game folder first"
                return@launchQuietly
            }
            val exists = runCatching { fs.exists("") }.getOrDefault(false)
            val isDirectory = runCatching { fs.isDirectory("") }.getOrDefault(false)
            gameRootStatus = when {
                !exists -> "Folder not found"
                !isDirectory -> "Not a folder"
                container.shizuku.service == null -> "Readable, but Shizuku is not connected"
                else -> "Ready"
            }
            commonArchives = COMMON_ARCHIVES.map { path ->
                path to runCatching { fs.exists(path) }.getOrDefault(false)
            }
        }
    }

    // ---- Archive browsing -----------------------------------------------------------------

    suspend fun listDirectory(path: String): DirectoryListing = withContext(Dispatchers.IO) {
        val fs = fileSystemOrFallback()
        val normalized = PathUtil.normalize(path)
        val items = fs.list(normalized).map { name ->
            val child = PathUtil.join(normalized, name)
            DirectoryItem(name, runCatching { fs.isDirectory(child) }.getOrDefault(false))
        }.sortedWith(compareBy({ !it.directory }, { it.name.lowercase() }))
        DirectoryListing(normalized, items)
    }

    /**
     * Lists an absolute path, ignoring the configured game root. Used by the folder browser so a
     * user can navigate to `Android/data/...` before choosing the game folder. Uses the Shizuku
     * service when connected, otherwise the app's own filesystem access.
     */
    suspend fun listAbsoluteDirectory(path: String): AbsoluteListing = withContext(Dispatchers.IO) {
        val normalized = when {
            path.isBlank() -> "/"
            else -> path.trimEnd('/').ifEmpty { "/" }
        }
        val service = container.shizuku.service
        try {
            val names: List<String>
            val isDirectory: (String) -> Boolean
            if (service != null) {
                names = service.list(normalized).toList()
                isDirectory = { child ->
                    runCatching { service.isDirectory(child) }.getOrDefault(false)
                }
            } else {
                val dir = File(normalized)
                names = dir.list()?.toList() ?: emptyList()
                isDirectory = { child -> File(child).isDirectory }
            }
            val items = names.map { name ->
                val child = if (normalized == "/") "/$name" else "$normalized/$name"
                DirectoryItem(name, isDirectory(child))
            }.sortedWith(compareBy({ !it.directory }, { it.name.lowercase() }))
            AbsoluteListing(normalized, items, null)
        } catch (t: Throwable) {
            AbsoluteListing(
                normalized,
                emptyList(),
                t.message ?: t.javaClass.simpleName,
            )
        }
    }

    fun openArchive(path: String) {
        val normalized = PathUtil.normalize(path)
        if (normalized.isEmpty()) {
            errorMessage = "Choose an archive path."
            return
        }
        runTask {
            closeSession()
            val fs = fileSystemOrFallback()
            val opened = ArchiveSession.open(normalized, fs, keys, container.workDir)
            session = opened
            preferences.lastArchive = normalized
            refreshArchiveEntries()
            statusMessage = "Opened ${PathUtil.fileName(normalized)}."
        }
    }

    fun closeArchive() {
        closeSession()
        archiveEntries = emptyList()
        archiveCrumbs = emptyList()
        archivePath = ""
        archiveDirty = false
    }

    fun archiveEnter(name: String) {
        val current = session ?: return
        current.enter(name)
        refreshArchiveEntries()
    }

    fun archiveUp() {
        val current = session ?: return
        if (current.up()) refreshArchiveEntries()
    }

    fun importFileIntoArchive(uri: Uri) {
        val current = session ?: return
        runTask {
            val name = sanitizeFileName(queryDisplayName(uri) ?: uri.lastPathSegment ?: "imported.bin")
            val temp = File.createTempFile("androidiv-import-", ".bin", container.workDir)
            try {
                resolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
                } ?: throw IllegalArgumentException("The selected file cannot be read.")
                current.addFile(name, temp, takeOwnership = true)
                refreshArchiveEntries()
                statusMessage = "Added $name (${formatBytes(temp.length())})."
            } catch (t: Throwable) {
                temp.delete()
                throw t
            }
        }
    }

    fun deleteArchiveEntry(name: String) {
        val current = session ?: return
        runTask {
            current.delete(name)
            refreshArchiveEntries()
            statusMessage = "Removed $name."
        }
    }

    fun extractArchiveEntry(name: String, uri: Uri) {
        val current = session ?: return
        runTask {
            val output = resolver.openOutputStream(uri)
                ?: throw IllegalArgumentException("The destination cannot be opened.")
            output.use { current.extract(name, it) }
            statusMessage = "Extracted $name."
        }
    }

    fun saveArchive() {
        val current = session ?: return
        if (!current.dirty) {
            statusMessage = "No changes to save."
            return
        }
        runTask {
            current.save()
            refreshArchiveEntries()
            statusMessage = "Saved ${PathUtil.fileName(current.path)}."
        }
    }

    private fun refreshArchiveEntries() {
        val current = session
        if (current == null) {
            archiveEntries = emptyList()
            archiveCrumbs = emptyList()
            archivePath = ""
            archiveDirty = false
            return
        }
        archiveEntries = current.entries()
        archiveCrumbs = current.crumbs()
        archivePath = current.path
        archiveDirty = current.dirty
    }

    private fun closeSession() {
        session?.close()
        session = null
    }

    // ---- OIV packages ---------------------------------------------------------------------

    fun loadOiv(uri: Uri) {
        runTask {
            val displayName = sanitizeFileName(queryDisplayName(uri) ?: "package.oiv")
            val temp = File(container.workDir, "oiv-${System.currentTimeMillis()}-$displayName")
            try {
                resolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
                } ?: throw IllegalArgumentException("The selected package cannot be read.")
                val pkg = OivPackage.open(temp)
                try {
                    val nodes = flatten(pkg.content)
                    val warnings = buildList {
                        if (pkg.target != "Five") {
                            add("This package targets \"${pkg.target}\", but AndroidIV currently installs GTA V (\"Five\") packages.")
                        }
                        if (nodes.any { it is OivPso }) {
                            add("PSO/META editing is not supported yet; the installer will stop at that step.")
                        }
                        if (nodes.filterIsInstance<OivArchive>().any { !it.type.equals("RPF7", true) }) {
                            add("Only RPF7 archives are supported; other archive types will fail.")
                        }
                    }
                    oiv?.file?.delete()
                    oiv = OivPreview(
                        file = temp,
                        name = pkg.metadata.name,
                        version = pkg.metadata.version,
                        author = pkg.metadata.author,
                        description = pkg.metadata.description,
                        largeDescription = pkg.metadata.largeDescription,
                        formatVersion = pkg.formatVersion,
                        target = pkg.target,
                        icon = pkg.icon,
                        addCount = nodes.count { it is OivAdd },
                        archiveCount = nodes.count { it is OivArchive },
                        textCount = nodes.count { it is OivText },
                        xmlCount = nodes.count { it is OivXml },
                        deleteCount = nodes.count { it is OivDelete },
                        defragmentationCount = nodes.count { it is OivDefragmentation },
                        psoCount = nodes.count { it is OivPso },
                        warnings = warnings,
                    )
                    oivReport = null
                } finally {
                    pkg.close()
                }
            } catch (t: Throwable) {
                temp.delete()
                throw t
            }
        }
    }

    fun clearOiv() {
        oiv?.file?.delete()
        oiv = null
        oivReport = null
        oivDryRun = false
    }

    fun updateOivDryRun(value: Boolean) {
        oivDryRun = value
    }

    fun installOiv() {
        val preview = oiv ?: return
        if (oivInstalling) return
        oivInstalling = true
        viewModelScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    val pkg = OivPackage.open(preview.file)
                    try {
                        val fs = fileSystemOrFallback()
                        val tempDir = File(container.workDir, "oiv-${System.currentTimeMillis()}").apply { mkdirs() }
                        OivInstaller(
                            fs = fs,
                            keys = keys,
                            tempDir = tempDir,
                            options = InstallOptions(useModsFolder = useModsFolder, dryRun = oivDryRun),
                        ).install(pkg)
                    } finally {
                        pkg.close()
                    }
                }
                oivReport = report
                statusMessage = if (oivDryRun) {
                    "Dry run finished: ${report.operations.size} operation(s)."
                } else {
                    "Installed ${report.operations.size} operation(s)."
                }
                if (!oivDryRun) refreshCommonArchives()
            } catch (t: Throwable) {
                errorMessage = t.message ?: t.javaClass.simpleName
            } finally {
                oivInstalling = false
            }
        }
    }

    // ---- Helpers --------------------------------------------------------------------------

    private fun fileSystemOrFallback(): GameFileSystem {
        val root = gameRoot.trim()
        require(root.isNotEmpty()) { "Set the game folder in Settings first." }
        return if (container.shizuku.service != null) {
            ShizukuFileSystem(root, container.shizuku)
        } else {
            // Lets the app work on folders it can already read, e.g. app-specific storage.
            LocalFileSystem(File(root))
        }
    }

    private fun runTask(block: suspend () -> Unit) {
        if (busy) {
            errorMessage = "Wait for the current operation to finish."
            return
        }
        viewModelScope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (t: Throwable) {
                errorMessage = t.message ?: t.javaClass.simpleName
            } finally {
                busy = false
            }
        }
    }

    private fun launchQuietly(block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { block() } }
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    private fun sanitizeFileName(name: String): String {
        val cleaned = name.substringAfterLast('/').substringAfterLast('\\').trim()
        return cleaned.ifEmpty { "file.bin" }
    }

    private fun flatten(nodes: List<OivNode>): List<OivNode> = buildList {
        for (node in nodes) {
            add(node)
            if (node is OivArchive) addAll(flatten(node.children))
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> "%.2f GiB".format(bytes / (1024.0 * 1024 * 1024))
        bytes >= 1024L * 1024 -> "%.1f MiB".format(bytes / (1024.0 * 1024))
        bytes >= 1024L -> "%.1f KiB".format(bytes / 1024.0)
        else -> "$bytes B"
    }

    override fun onCleared() {
        closeSession()
        super.onCleared()
    }

    companion object {
        val COMMON_ARCHIVES = listOf(
            "common.rpf",
            "x64a.rpf",
            "x64b.rpf",
            "x64c.rpf",
            "x64d.rpf",
            "x64e.rpf",
            "x64f.rpf",
            "x64g.rpf",
            "update/update.rpf",
            "mods/update/update.rpf",
        )
    }
}
