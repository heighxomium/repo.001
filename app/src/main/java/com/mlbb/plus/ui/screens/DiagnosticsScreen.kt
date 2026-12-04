package com.mlbb.plus.ui.screens

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.mlbb.plus.AppLogger
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppTopBar
import com.mlbb.plus.ui.components.screenBackground
import com.mlbb.plus.ui.theme.AppDimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shows this run's full log and shares it. The log is written by [AppLogger]. Sharing goes
 * through a snapshot copy in the cache directory, which the app's FileProvider serves.
 */
@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var sharing by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            loading = true
            lines = withContext(Dispatchers.IO) { AppLogger.readActiveLog().lines() }
            loading = false
        }
    }

    fun share() {
        scope.launch {
            sharing = true
            val file = withContext(Dispatchers.IO) { AppLogger.prepareShareCopy(context) }
            sharing = false
            if (file == null) return@launch
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("MLBB Plus log", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "Share MLBB Plus log"))
        }
    }

    LaunchedEffect(Unit) { reload() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        AppTopBar(
            title = "Diagnostics",
            subtitle = "This run's log",
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = AppDimens.Space16, vertical = AppDimens.Space8),
            verticalArrangement = Arrangement.spacedBy(AppDimens.Space8)
        ) {
            Text(
                text = "Logs from earlier runs are saved to Downloads/MLBB Plus.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.Space8)) {
                AppButton(onClick = { reload() }, enabled = !loading && !sharing) {
                    Text("Refresh")
                }
                AppButton(
                    onClick = { share() },
                    enabled = !loading && !sharing && lines.isNotEmpty(),
                    loading = sharing
                ) {
                    Text("Share full log")
                }
            }
            when {
                loading && lines.isEmpty() -> Text(
                    text = "Loading the log...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                lines.isEmpty() -> Text(
                    text = "No log entries yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                else -> LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    items(lines) { line ->
                        Text(
                            text = line,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
