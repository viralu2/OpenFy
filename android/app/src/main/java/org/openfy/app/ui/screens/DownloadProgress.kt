package org.openfy.app.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.openfy.app.R

internal data class Transfer(val received: Long = 0, val total: Long = 0)

@Composable
internal fun DownloadProgress(transfer: Transfer) {
    val (received, total) = transfer
    if (total <= 0) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(stringResource(R.string.downloading, received / 1e6), style = MaterialTheme.typography.bodyMedium)
        return
    }
    val fraction = (received.toDouble() / total).coerceIn(0.0, 1.0)
    LinearProgressIndicator({ fraction.toFloat() }, Modifier.fillMaxWidth())
    Text(
        stringResource(R.string.recording_progress, received / 1e6, total / 1e6,
            received.coerceAtMost(total) * 100 / total),
        style = MaterialTheme.typography.bodyMedium
    )
}
