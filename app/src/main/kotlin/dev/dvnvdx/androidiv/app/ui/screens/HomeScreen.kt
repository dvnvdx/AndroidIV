package dev.dvnvdx.androidiv.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.dvnvdx.androidiv.app.shizuku.ShizukuState
import dev.dvnvdx.androidiv.app.ui.AppViewModel
import dev.dvnvdx.androidiv.app.ui.Screen
import dev.dvnvdx.androidiv.app.ui.components.AbsoluteFolderPickerDialog
import dev.dvnvdx.androidiv.app.ui.components.DirectoryPickerDialog
import dev.dvnvdx.androidiv.app.ui.components.KeyValueRow
import dev.dvnvdx.androidiv.app.ui.components.SectionCard
import dev.dvnvdx.androidiv.app.ui.components.StatusBadge
import dev.dvnvdx.androidiv.app.ui.components.Tone
import dev.dvnvdx.androidiv.app.ui.components.shizukuStatusDescription
import dev.dvnvdx.androidiv.app.ui.components.shizukuStatusText
import dev.dvnvdx.androidiv.app.ui.components.shizukuStatusTone

@Composable
fun HomeScreen(
    viewModel: AppViewModel,
    onOpenArchive: (String) -> Unit,
    onNavigate: (Screen) -> Unit,
) {
    var showArchivePicker by remember { mutableStateOf(false) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var showFolderPicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Header()
        ShizukuCard(viewModel)
        GameFolderCard(
            viewModel = viewModel,
            onChangeFolder = { showFolderDialog = true },
        )
        QuickActions(
            onBrowse = { showArchivePicker = true },
            onInstall = { onNavigate(Screen.Oiv) },
            onKeys = { onNavigate(Screen.Keys) },
        )
        CommonArchivesCard(
            viewModel = viewModel,
            onOpenArchive = onOpenArchive,
        )
        Text(
            text = "AndroidIV never includes GTA V keys. Import your own key files from the Keys tab.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (showArchivePicker) {
        DirectoryPickerDialog(
            viewModel = viewModel,
            title = "Open RPF archive",
            fileFilter = { it.endsWith(".rpf", ignoreCase = true) },
            onDismiss = { showArchivePicker = false },
            onPick = { path ->
                showArchivePicker = false
                onOpenArchive(path)
            },
        )
    }

    if (showFolderDialog) {
        var value by remember { mutableStateOf(viewModel.gameRoot) }
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            title = { Text("Game folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter the absolute path to the folder that contains common.rpf and update/. " +
                            "Shizuku is required for Android/data.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        label = { Text("Path") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        onClick = {
                            showFolderDialog = false
                            showFolderPicker = true
                        },
                    ) { Text("Browse folders") }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateGameRoot(value)
                        showFolderDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showFolderDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showFolderPicker) {
        AbsoluteFolderPickerDialog(
            viewModel = viewModel,
            title = "Choose the game folder",
            initialPath = viewModel.gameRoot.ifBlank { "/storage/emulated/0" },
            onDismiss = { showFolderPicker = false },
            onPick = { picked ->
                viewModel.updateGameRoot(picked)
                showFolderPicker = false
            },
        )
    }
}

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Icon(
                imageVector = Icons.Default.Archive,
                contentDescription = null,
                modifier = Modifier.padding(12.dp).size(32.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text("AndroidIV", style = MaterialTheme.typography.headlineMedium)
            Text(
                "GTA V archive editor for Android",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ShizukuCard(viewModel: AppViewModel) {
    val state by viewModel.shizukuState.collectAsStateWithLifecycle()

    SectionCard(title = "Shizuku") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusBadge(shizukuStatusText(state), shizukuStatusTone(state))
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { viewModel.refreshShizuku() }) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Re-check")
            }
        }
        Text(
            text = shizukuStatusDescription(state),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val current = state
        when (current) {
            ShizukuState.PermissionRequired -> {
                Button(onClick = { viewModel.requestShizukuPermission() }) {
                    Text("Grant Shizuku permission")
                }
            }
            ShizukuState.StartingService -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Starting the privileged service…")
                }
            }
            is ShizukuState.Ready -> {
                KeyValueRow(
                    label = "Identity",
                    value = if (current.uid == 0) "root (uid 0)" else "shell (uid ${current.uid})",
                )
            }
            else -> Unit
        }
    }
}

@Composable
private fun GameFolderCard(
    viewModel: AppViewModel,
    onChangeFolder: () -> Unit,
) {
    val tone = when (viewModel.gameRootStatus) {
        "Ready" -> Tone.Positive
        "Folder not found", "Not a folder" -> Tone.Warning
        else -> Tone.Neutral
    }
    SectionCard(title = "Game folder") {
        SelectionContainer {
            Text(
                text = viewModel.gameRoot,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusBadge(viewModel.gameRootStatus, tone)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onChangeFolder) {
                Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Change")
            }
        }
        if (viewModel.gameRootStatus != "Ready") {
            Text(
                text = "Common archives are listed once the folder is readable. Use Shizuku for Android/data.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun QuickActions(
    onBrowse: () -> Unit,
    onInstall: () -> Unit,
    onKeys: () -> Unit,
) {
    SectionCard(title = "Actions") {
        ActionButton(Icons.Default.Archive, "Browse an RPF archive", onBrowse)
        ActionButton(Icons.Default.Extension, "Install an OIV package", onInstall)
        ActionButton(Icons.Default.Key, "Manage encryption keys", onKeys)
    }
}

@Composable
private fun ActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    FilledTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun CommonArchivesCard(
    viewModel: AppViewModel,
    onOpenArchive: (String) -> Unit,
) {
    SectionCard(title = "Common archives") {
        if (viewModel.commonArchives.isEmpty()) {
            Text(
                text = "No archive list yet. Set the game folder, then tap Re-check.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            viewModel.commonArchives.forEachIndexed { index, (path, exists) ->
                if (index > 0) HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = exists) { onOpenArchive(path) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (exists) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = if (exists) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        },
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = path,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (exists) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    if (exists) {
                        Text("Open", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
