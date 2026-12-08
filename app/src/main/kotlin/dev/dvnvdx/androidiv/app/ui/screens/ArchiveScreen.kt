package dev.dvnvdx.androidiv.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.dvnvdx.androidiv.app.archive.ArchiveEntry
import dev.dvnvdx.androidiv.app.ui.AppViewModel
import dev.dvnvdx.androidiv.app.ui.components.KeyValueRow
import dev.dvnvdx.androidiv.app.ui.components.StatusBadge
import dev.dvnvdx.androidiv.app.ui.components.Tone
import dev.dvnvdx.androidiv.app.ui.components.formatBytes
import dev.dvnvdx.androidiv.core.vfs.PathUtil

@Composable
fun ArchiveScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val addLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importFileIntoArchive(uri)
    }
    var pendingExtract by remember { mutableStateOf<String?>(null) }
    val extractLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val name = pendingExtract
        pendingExtract = null
        if (uri != null && name != null) viewModel.extractArchiveEntry(name, uri)
    }

    var selected by remember { mutableStateOf<ArchiveEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<String?>(null) }

    val session = viewModel.session

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (viewModel.archivePath.isEmpty()) {
                        "Archive"
                    } else {
                        PathUtil.fileName(viewModel.archivePath)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (viewModel.archiveCrumbs.isEmpty()) {
                        "root"
                    } else {
                        "/" + viewModel.archiveCrumbs.joinToString("/")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = { addLauncher.launch(arrayOf("*/*")) },
                enabled = session != null && !viewModel.busy,
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add file")
            }
            IconButton(
                onClick = { viewModel.saveArchive() },
                enabled = session != null && viewModel.archiveDirty && !viewModel.busy,
            ) {
                Icon(Icons.Default.Save, contentDescription = "Save archive")
            }
        }

        if (viewModel.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        if (session == null) {
            EmptyArchive(onBack)
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { viewModel.archiveUp() },
                    enabled = viewModel.archiveCrumbs.isNotEmpty(),
                ) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Up")
                }
                Spacer(Modifier.weight(1f))
                StatusBadge(
                    text = session.encryption.name,
                    tone = if (viewModel.archiveDirty) Tone.Warning else Tone.Neutral,
                )
                TextButton(onClick = onBack) { Text("Close") }
            }

            if (viewModel.archiveDirty) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(
                        text = "Unsaved changes. Tap the save icon to rebuild this archive.",
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            if (viewModel.archiveEntries.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "This folder is empty.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(viewModel.archiveEntries, key = { it.name + ":" + it.directory }) { entry ->
                        ArchiveRow(
                            entry = entry,
                            onClick = {
                                if (entry.directory) {
                                    viewModel.archiveEnter(entry.name)
                                } else {
                                    selected = entry
                                }
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    selected?.let { entry ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(entry.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    KeyValueRow("Type", if (entry.directory) "Folder" else entry.detail)
                    if (!entry.directory) {
                        KeyValueRow("Size", formatBytes(entry.size))
                    }
                }
            },
            confirmButton = {
                if (!entry.directory) {
                    Button(
                        onClick = {
                            selected = null
                            pendingExtract = entry.name
                            extractLauncher.launch(entry.name)
                        },
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Extract")
                    }
                }
            },
            dismissButton = {
                Row {
                    if (!entry.directory) {
                        TextButton(
                            onClick = {
                                selected = null
                                deleteTarget = entry.name
                            },
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete")
                        }
                    }
                    TextButton(onClick = { selected = null }) { Text("Cancel") }
                }
            },
        )
    }

    deleteTarget?.let { name ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete $name?") },
            text = { Text("The entry is removed from the archive tree. Nothing is written until you save.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteArchiveEntry(name)
                        deleteTarget = null
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ArchiveRow(entry: ArchiveEntry, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (entry.directory) Icons.Default.Folder else Icons.Default.InsertDriveFile,
            contentDescription = null,
            tint = if (entry.directory) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (entry.directory) entry.detail else "${formatBytes(entry.size)} · ${entry.detail}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyArchive(onBack: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Default.InsertDriveFile,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Text("No archive open", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "Open an RPF from the Home tab, or check that the game folder and Shizuku are configured.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        TextButton(onClick = onBack) { Text("Back to Home") }
    }
}
