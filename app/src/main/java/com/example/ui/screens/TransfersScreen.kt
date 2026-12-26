package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.PathUtils
import com.example.core.TransferStatus
import com.example.database.TransferTaskEntity
import com.example.ui.components.EmptyStateView
import com.example.ui.components.RuskHairline
import com.example.ui.theme.RuskMonoSmallStyle
import com.example.ui.theme.RuskWarnAmber

@Composable
fun TransfersScreen(
    transfers: List<TransferTaskEntity>,
    onPause: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
    onClearFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeCount = transfers.count {
        it.status in setOf("QUEUED", "CONNECTING", "RUNNING", "RECONNECTING", "VERIFYING")
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Transfers", style = MaterialTheme.typography.headlineSmall)
                Text(
                    if (activeCount == 0) "Idle" else "$activeCount active",
                    style = RuskMonoSmallStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (transfers.any { it.status in setOf("COMPLETED", "FAILED", "CANCELLED") }) {
                TextButton(
                    onClick = onClearFinished,
                    modifier = Modifier.testTag("transfers_clear_button")
                ) {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear finished")
                }
            }
        }
        RuskHairline()

        if (transfers.isEmpty()) {
            EmptyStateView(
                title = "No transfers",
                subtitle = "Copy, move, upload, and download jobs appear here with live speed, ETA, and integrity verification."
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(transfers, key = { it.id }) { task ->
                    TransferRow(
                        task = task,
                        onPause = { onPause(task.id) },
                        onRetry = { onRetry(task.id) },
                        onCancel = { onCancel(task.id) }
                    )
                    RuskHairline(modifier = Modifier.padding(start = 52.dp))
                }
            }
        }
    }
}

@Composable
private fun TransferRow(
    task: TransferTaskEntity,
    onPause: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit
) {
    val status = runCatching { TransferStatus.valueOf(task.status) }.getOrDefault(TransferStatus.QUEUED)
    val progress = if (task.totalBytes > 0L) {
        (task.transferredBytes.toFloat() / task.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val statusColor = when (status) {
        TransferStatus.COMPLETED -> MaterialTheme.colorScheme.primary
        TransferStatus.FAILED -> MaterialTheme.colorScheme.error
        TransferStatus.INTERRUPTED, TransferStatus.PAUSED, TransferStatus.RECONNECTING -> RuskWarnAmber
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = when (status) {
                    TransferStatus.COMPLETED -> Icons.Outlined.CheckCircle
                    TransferStatus.FAILED -> Icons.Outlined.ErrorOutline
                    else -> Icons.Outlined.SwapHoriz
                },
                contentDescription = status.label,
                tint = statusColor,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val details = buildString {
                    append(task.operation)
                    append(" · ")
                    append(status.label)
                    if (task.totalBytes > 0L) {
                        append(" · ")
                        append("${PathUtils.formatBytes(task.transferredBytes)} / ${PathUtils.formatBytes(task.totalBytes)}")
                    }
                    if (status == TransferStatus.RUNNING && task.speedBytesPerSec > 0L) {
                        append(" · ${PathUtils.formatSpeed(task.speedBytesPerSec)}")
                        append(" · ETA ${PathUtils.formatEta(task.totalBytes - task.transferredBytes, task.speedBytesPerSec)}")
                    }
                }
                Text(
                    text = details,
                    style = RuskMonoSmallStyle,
                    color = statusColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            when (status) {
                TransferStatus.RUNNING -> {
                    IconButton(onClick = onPause) {
                        Icon(Icons.Outlined.Pause, contentDescription = "Pause", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Outlined.Close, contentDescription = "Cancel", modifier = Modifier.size(18.dp))
                    }
                }
                TransferStatus.PAUSED, TransferStatus.FAILED, TransferStatus.INTERRUPTED -> {
                    IconButton(onClick = onRetry) {
                        Icon(
                            imageVector = if (status == TransferStatus.PAUSED) Icons.Outlined.PlayArrow else Icons.Outlined.Refresh,
                            contentDescription = "Resume or retry",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                TransferStatus.QUEUED, TransferStatus.CONNECTING, TransferStatus.RECONNECTING, TransferStatus.VERIFYING -> {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Outlined.Close, contentDescription = "Cancel", modifier = Modifier.size(18.dp))
                    }
                }
                TransferStatus.COMPLETED, TransferStatus.CANCELLED -> Unit
            }
        }

        if (status in setOf(TransferStatus.RUNNING, TransferStatus.VERIFYING, TransferStatus.CONNECTING, TransferStatus.RECONNECTING)) {
            Spacer(Modifier.height(6.dp))
            if (task.totalBytes > 0L && status == TransferStatus.RUNNING) {
                LinearProgressIndicator(
                    drawStopIndicator = {}, gapSize = 0.dp,
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 34.dp, end = 8.dp)
                        .height(3.dp)
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 34.dp, end = 8.dp)
                        .height(3.dp)
                )
            }
        }

        task.errorMessage?.let { msg ->
            Spacer(Modifier.height(4.dp))
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = if (status == TransferStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 34.dp, end = 8.dp)
            )
        }
        task.verifiedSha256?.let { hash ->
            Text(
                text = "SHA-256 verified: ${hash.take(16)}…",
                style = RuskMonoSmallStyle,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 34.dp, top = 2.dp)
            )
        }
    }
}
