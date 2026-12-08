package dev.dvnvdx.androidiv.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.dvnvdx.androidiv.app.BuildConfig
import dev.dvnvdx.androidiv.app.data.AppPreferences
import dev.dvnvdx.androidiv.app.shizuku.ShizukuState
import dev.dvnvdx.androidiv.app.ui.AppViewModel
import dev.dvnvdx.androidiv.app.ui.components.AbsoluteFolderPickerDialog
import dev.dvnvdx.androidiv.app.ui.components.KeyValueRow
import dev.dvnvdx.androidiv.app.ui.components.SectionCard
import dev.dvnvdx.androidiv.app.ui.components.StatusBadge
import dev.dvnvdx.androidiv.app.ui.components.shizukuStatusDescription
import dev.dvnvdx.androidiv.app.ui.components.shizukuStatusText
import dev.dvnvdx.androidiv.app.ui.components.shizukuStatusTone

@Composable
fun SettingsScreen(viewModel: AppViewModel) {
    var folder by remember { mutableStateOf(viewModel.gameRoot) }
    var showBrowser by remember { mutableStateOf(false) }
    val shizuku by viewModel.shizukuState.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)

        SectionCard(title = "Game folder") {
            OutlinedTextField(
                value = folder,
                onValueChange = { folder = it },
                label = { Text("Absolute path") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { showBrowser = true }) { Text("Browse") }
                TextButton(onClick = { folder = viewModel.gameRoot }) { Text("Reset") }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = { viewModel.updateGameRoot(folder) },
                    enabled = folder.trim() != viewModel.gameRoot,
                ) { Text("Save path") }
            }
            SelectionContainer {
                Text(
                    text = "Current: ${viewModel.gameRoot}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionCard(title = "Shizuku") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(shizukuStatusText(shizuku), shizukuStatusTone(shizuku))
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { viewModel.refreshShizuku() }) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Re-check")
                }
            }
            Text(
                shizukuStatusDescription(shizuku),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val current = shizuku
            when (current) {
                ShizukuState.PermissionRequired -> Button(
                    onClick = { viewModel.requestShizukuPermission() },
                ) { Text("Grant permission") }

                is ShizukuState.Ready -> KeyValueRow(
                    "Identity",
                    if (current.uid == 0) "root (uid 0)" else "shell (uid ${current.uid})",
                )

                else -> Unit
            }
        }

        SectionCard(title = "Installing mods") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Use mods folder", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Write loose files and edited archives under mods/ instead of overwriting the base game.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = viewModel.useModsFolder,
                    onCheckedChange = { viewModel.updateUseModsFolder(it) },
                )
            }
        }

        SectionCard(title = "Appearance") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeChip("System", AppPreferences.THEME_SYSTEM, viewModel.themeMode) {
                    viewModel.updateThemeMode(it)
                }
                ThemeChip("Light", AppPreferences.THEME_LIGHT, viewModel.themeMode) {
                    viewModel.updateThemeMode(it)
                }
                ThemeChip("Dark", AppPreferences.THEME_DARK, viewModel.themeMode) {
                    viewModel.updateThemeMode(it)
                }
            }
        }

        SectionCard(title = "Storage") {
            Text(
                "Temporary files are used while installing packages and rebuilding archives.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { viewModel.clearCache() }) {
                Text("Clear temporary files")
            }
        }

        SectionCard(title = "About") {
            KeyValueRow("Version", BuildConfig.VERSION_NAME)
            HorizontalDivider()
            Text(
                "AndroidIV is an editor and archive manager for GTA V on Android, inspired by OpenIV. " +
                    "It is not affiliated with Rockstar Games or the OpenIV team.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "GTA V keys and game data are not included. Use files from a copy of the game you own.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showBrowser) {
        AbsoluteFolderPickerDialog(
            viewModel = viewModel,
            title = "Choose the game folder",
            initialPath = folder.ifBlank { "/storage/emulated/0" },
            onDismiss = { showBrowser = false },
            onPick = { picked ->
                folder = picked
                showBrowser = false
            },
        )
    }
}

@Composable
private fun ThemeChip(
    label: String,
    value: String,
    selected: String,
    onSelect: (String) -> Unit,
) {
    FilterChip(
        selected = selected == value,
        onClick = { onSelect(value) },
        label = { Text(label) },
    )
}
