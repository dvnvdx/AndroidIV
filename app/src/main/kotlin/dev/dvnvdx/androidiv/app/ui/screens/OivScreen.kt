package dev.dvnvdx.androidiv.app.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.dvnvdx.androidiv.app.ui.AppViewModel
import dev.dvnvdx.androidiv.app.ui.OivPreview
import dev.dvnvdx.androidiv.app.ui.components.KeyValueRow
import dev.dvnvdx.androidiv.app.ui.components.SectionCard
import dev.dvnvdx.androidiv.app.ui.components.StatusBadge
import dev.dvnvdx.androidiv.app.ui.components.Tone
import dev.dvnvdx.androidiv.core.oiv.InstallOperation
import dev.dvnvdx.androidiv.core.oiv.InstallReport

@Composable
fun OivScreen(viewModel: AppViewModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.loadOiv(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Install OIV package", style = MaterialTheme.typography.headlineSmall)
        Text(
            "OpenIV packages (.oiv) are ZIP files with an assembly.xml. Loose files, text/XML edits and RPF7 archive contents are supported.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (viewModel.busy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("Working…")
            }
        }

        FilledTonalButton(
            onClick = { picker.launch(arrayOf("*/*")) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !viewModel.busy,
        ) {
            Icon(Icons.Default.Extension, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Choose .oiv package")
        }

        viewModel.oiv?.let { preview ->
            PackageCard(preview)
            OptionsCard(viewModel)
            InstallCard(viewModel, preview)
        }

        viewModel.oivReport?.let { report ->
            ReportCard(report)
        }

        if (viewModel.oiv == null) {
            SectionCard(title = "What gets installed") {
                Text(
                    "AndroidIV applies the package commands in order. When the mods folder option is on, loose files and edited archives are written under mods/ so the base game stays untouched.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PackageCard(preview: OivPreview) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val bitmap = remember(preview.icon) {
                preview.icon?.let { bytes ->
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)),
                )
            } else {
                Icon(
                    Icons.Default.Extension,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    preview.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "v${preview.version} · ${preview.author}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusBadge(
                text = if (preview.target == "Five") "GTA V" else preview.target,
                tone = if (preview.target == "Five") Tone.Positive else Tone.Warning,
            )
        }

        HorizontalDivider()

        if (preview.description.isNotBlank()) {
            Text(preview.description, style = MaterialTheme.typography.bodyMedium)
        }
        preview.largeDescription?.let { large ->
            Text(
                large,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        KeyValueRow("Format", preview.formatVersion)
        KeyValueRow(
            "Contents",
            buildString {
                append("${preview.addCount} add")
                if (preview.deleteCount > 0) append(", ${preview.deleteCount} delete")
                if (preview.archiveCount > 0) append(", ${preview.archiveCount} archive")
                if (preview.textCount > 0) append(", ${preview.textCount} text")
                if (preview.xmlCount > 0) append(", ${preview.xmlCount} xml")
                if (preview.psoCount > 0) append(", ${preview.psoCount} pso")
                if (preview.defragmentationCount > 0) append(", ${preview.defragmentationCount} defrag")
            },
        )

        preview.warnings.forEach { warning ->
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    warning,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun OptionsCard(viewModel: AppViewModel) {
    SectionCard(title = "Install options") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Install into mods folder", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Writes loose files under mods/ and copies a base archive on first edit.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = viewModel.useModsFolder,
                onCheckedChange = { viewModel.updateUseModsFolder(it) },
            )
        }
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Dry run", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Apply the package in the preview only and show what would change.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = viewModel.oivDryRun,
                onCheckedChange = { viewModel.updateOivDryRun(it) },
            )
        }
    }
}

@Composable
private fun InstallCard(viewModel: AppViewModel, preview: OivPreview) {
    SectionCard(title = "Install") {
        val canInstall = preview.target == "Five" && !viewModel.busy && !viewModel.oivInstalling
        Button(
            onClick = { viewModel.installOiv() },
            modifier = Modifier.fillMaxWidth(),
            enabled = canInstall,
        ) {
            if (viewModel.oivInstalling) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(if (viewModel.oivDryRun) "Run dry install" else "Install package")
        }
        if (preview.target != "Five") {
            Text(
                "This package targets ${preview.target}. AndroidIV only installs GTA V packages.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        TextButton(
            onClick = { viewModel.clearOiv() },
            enabled = !viewModel.oivInstalling,
        ) {
            Text("Clear package")
        }
    }
}

@Composable
private fun ReportCard(report: InstallReport) {
    SectionCard(title = "Result") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(Modifier.width(8.dp))
            Text("${report.operations.size} operation(s)")
        }
        if (report.warnings.isNotEmpty()) {
            HorizontalDivider()
            Text("Warnings", style = MaterialTheme.typography.titleSmall)
            report.warnings.forEach { warning ->
                Text(
                    warning,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        HorizontalDivider()
        val visible = report.operations.take(200)
        visible.forEach { operation ->
            OperationRow(operation)
        }
        if (report.operations.size > visible.size) {
            Text(
                "…and ${report.operations.size - visible.size} more.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OperationRow(operation: InstallOperation) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                operation.kind,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                operation.path.ifEmpty { "(archive root)" },
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
        }
        if (operation.detail.isNotBlank()) {
            Text(
                operation.detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
