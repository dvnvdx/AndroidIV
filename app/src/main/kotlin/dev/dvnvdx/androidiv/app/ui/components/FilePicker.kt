package dev.dvnvdx.androidiv.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.dvnvdx.androidiv.app.ui.AppViewModel
import dev.dvnvdx.androidiv.app.ui.DirectoryListing
import dev.dvnvdx.androidiv.core.vfs.PathUtil

@Composable
fun DirectoryPickerDialog(
    viewModel: AppViewModel,
    title: String,
    initialPath: String = "",
    onlyDirectories: Boolean = false,
    fileFilter: (String) -> Boolean = { true },
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var path by remember { mutableStateOf(PathUtil.normalize(initialPath)) }
    var listing by remember { mutableStateOf<DirectoryListing?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(path) {
        loading = true
        error = null
        try {
            listing = viewModel.listDirectory(path)
        } catch (t: Throwable) {
            error = t.message ?: t.javaClass.simpleName
            listing = DirectoryListing(path, emptyList())
        } finally {
            loading = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(title)
                Text(
                    text = if (path.isEmpty()) "Game folder" else path,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { path = PathUtil.parent(path) },
                        enabled = path.isNotEmpty(),
                    ) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "Up")
                    }
                    Text(
                        text = when {
                            error != null -> error!!
                            loading -> "Loading…"
                            (listing?.items?.isEmpty() != false) -> "Empty folder"
                            else -> "${listing!!.items.size} entries"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (error != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(4.dp))
                LazyColumn(Modifier.fillMaxWidth().height(300.dp)) {
                    val entries = listing?.items ?: emptyList()
                    items(entries) { item ->
                        if (item.directory) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { path = PathUtil.join(path, item.name) }
                                    .padding(horizontal = 4.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Default.Folder, contentDescription = null)
                                Spacer(Modifier.width(12.dp))
                                Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        } else if (!onlyDirectories && fileFilter(item.name)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPick(PathUtil.join(path, item.name)) }
                                    .padding(horizontal = 4.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Default.InsertDriveFile, contentDescription = null)
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = item.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (onlyDirectories) {
                TextButton(onClick = { onPick(path) }) { Text("Use this folder") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/**
 * Browses absolute paths (independent of the configured game root) so the user can reach
 * `/storage/emulated/0/Android/data/...` before the game folder is set.
 */
@Composable
fun AbsoluteFolderPickerDialog(
    viewModel: AppViewModel,
    title: String = "Choose folder",
    initialPath: String = "/storage/emulated/0",
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var path by remember { mutableStateOf(initialPath.ifBlank { "/storage/emulated/0" }) }
    var listing by remember { mutableStateOf<dev.dvnvdx.androidiv.app.ui.AbsoluteListing?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(path) {
        loading = true
        listing = viewModel.listAbsoluteDirectory(path)
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(title)
                Text(
                    text = path,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { path = absoluteParent(path) },
                        enabled = path.trimEnd('/').isNotEmpty() && path != "/",
                    ) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "Up")
                    }
                    Text(
                        text = when {
                            listing?.error != null -> listing!!.error!!
                            loading -> "Loading…"
                            listing?.items.isNullOrEmpty() -> "Empty folder"
                            else -> "${listing!!.items.size} entries"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (listing?.error != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(4.dp))
                LazyColumn(Modifier.fillMaxWidth().height(340.dp)) {
                    val directories = listing?.items?.filter { it.directory } ?: emptyList()
                    items(directories) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { path = absoluteJoin(path, item.name) }
                                .padding(horizontal = 4.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = null)
                            Spacer(Modifier.width(12.dp))
                            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(path) }) { Text("Use this folder") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

private fun absoluteJoin(base: String, name: String): String =
    if (base == "/") "/$name" else "${base.trimEnd('/')}/$name"

private fun absoluteParent(path: String): String {
    val trimmed = path.trimEnd('/')
    if (trimmed.isEmpty() || trimmed == "/") return "/"
    val index = trimmed.lastIndexOf('/')
    return if (index <= 0) "/" else trimmed.substring(0, index)
}
