package dev.dvnvdx.androidiv.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import dev.dvnvdx.androidiv.app.data.KeyFileStatus
import dev.dvnvdx.androidiv.app.ui.AppViewModel
import dev.dvnvdx.androidiv.app.ui.components.SectionCard
import dev.dvnvdx.androidiv.app.ui.components.StatusBadge
import dev.dvnvdx.androidiv.app.ui.components.Tone
import dev.dvnvdx.androidiv.app.ui.components.formatBytes

@Composable
fun KeysScreen(viewModel: AppViewModel) {
    var pendingKey by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val name = pendingKey
        pendingKey = null
        if (uri != null && name != null) viewModel.importKey(name, uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Encryption keys", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Retail GTA V archives are encrypted. AndroidIV never ships the keys; export them from the game copy you own and import the files here. OPEN archives work without any keys.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "No keys are included with AndroidIV.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(
                    text = when {
                        viewModel.keys.hasAes && viewModel.keys.hasNg -> "NG + AES"
                        viewModel.keys.hasNg -> "NG ready"
                        viewModel.keys.hasAes -> "AES ready"
                        else -> "No keys"
                    },
                    tone = if (viewModel.keys.hasAes || viewModel.keys.hasNg) Tone.Positive else Tone.Neutral,
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { viewModel.reloadKeys() }) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reload")
                }
            }
            viewModel.keysError?.let { error ->
                Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }

        SectionCard(title = "Key files") {
            viewModel.keyStatuses.forEachIndexed { index, status ->
                if (index > 0) HorizontalDivider()
                KeyRow(
                    status = status,
                    onImport = {
                        pendingKey = status.name
                        picker.launch(arrayOf("*/*"))
                    },
                    onDelete = { viewModel.deleteKey(status.name) },
                )
            }
        }

        SectionCard(title = "Which files do I need?") {
            Text(
                "• NG archives need all three files: gtav_ng_key.dat, gtav_ng_decrypt_tables.dat and gtav_hash_lut.dat. Importing only one or two is rejected.",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "• AES archives need gtav_aes_key.dat (32 bytes).",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "• AndroidIV can write OPEN archives without any keys, which is what most mods use.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun KeyRow(
    status: KeyFileStatus,
    onImport: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (status.present) Icons.Default.CheckCircle else Icons.Default.Key,
            contentDescription = null,
            tint = if (status.present) {
                MaterialTheme.colorScheme.tertiary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(status.label, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = status.name,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (status.present) {
                    "${status.hint} · imported (${formatBytes(status.size)})"
                } else {
                    status.hint
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onImport) {
            Text(if (status.present) "Replace" else "Import")
        }
        if (status.present) {
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Delete ${status.label}")
            }
        }
    }
}
