package dev.dvnvdx.androidiv.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.dvnvdx.androidiv.app.shizuku.ShizukuState

enum class Tone { Neutral, Positive, Warning, Negative, Accent }

@Composable
fun Tone.color(): Color = when (this) {
    Tone.Neutral -> MaterialTheme.colorScheme.onSurfaceVariant
    Tone.Positive -> MaterialTheme.colorScheme.tertiary
    Tone.Warning -> MaterialTheme.colorScheme.primary
    Tone.Negative -> MaterialTheme.colorScheme.error
    Tone.Accent -> MaterialTheme.colorScheme.secondary
}

@Composable
fun StatusBadge(text: String, tone: Tone = Tone.Neutral) {
    val color = tone.color()
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
fun KeyValueRow(label: String, value: String, monospace: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            modifier = Modifier.width(104.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            style = if (monospace) {
                MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
            } else {
                MaterialTheme.typography.bodyMedium
            },
        )
    }
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.2f GiB".format(bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> "%.1f MiB".format(bytes / (1024.0 * 1024))
    bytes >= 1024L -> "%.1f KiB".format(bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
fun VerticalSpacer(height: Int) {
    Spacer(Modifier.height(height.dp))
}

fun shizukuStatusText(state: ShizukuState): String = when (state) {
    ShizukuState.Checking -> "Checking"
    ShizukuState.NotAvailable -> "Not running"
    ShizukuState.Unsupported -> "Unsupported"
    ShizukuState.PermissionRequired -> "Permission needed"
    ShizukuState.StartingService -> "Starting"
    is ShizukuState.Ready -> "Ready"
    is ShizukuState.Failed -> "Error"
}

fun shizukuStatusTone(state: ShizukuState): Tone = when (state) {
    is ShizukuState.Ready -> Tone.Positive
    ShizukuState.PermissionRequired, ShizukuState.StartingService -> Tone.Warning
    is ShizukuState.Failed -> Tone.Negative
    else -> Tone.Neutral
}

fun shizukuStatusDescription(state: ShizukuState): String = when (state) {
    ShizukuState.Checking -> "Looking for Shizuku…"
    ShizukuState.NotAvailable ->
        "Shizuku is not installed or not running. Install Shizuku, start it, then tap Re-check."
    ShizukuState.Unsupported -> "This Shizuku version is too old. AndroidIV needs Shizuku 11 or newer."
    ShizukuState.PermissionRequired -> "AndroidIV needs Shizuku permission to access game files."
    ShizukuState.StartingService -> "Starting a shell-privileged file service."
    is ShizukuState.Ready ->
        "The privileged file service is connected. Android/data and update archives are available."
    is ShizukuState.Failed -> state.message
}
