package com.mlbb.plus.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.mlbb.plus.ui.components.AppButton
import com.mlbb.plus.ui.components.AppCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private const val RAW_TEST_URL = "https://raw.githubusercontent.com/heighxomium/repo.001/refs/heads/main/ruff.toml"
private const val MAX_TEST_BYTES = 1024 * 1024

/** Only this file is allowed: do not send a pasted credential to another host. */
internal fun isRawTestUrl(value: String): Boolean = try {
    val url = URL(value)
    url.protocol == "https" && url.host == "raw.githubusercontent.com" &&
        url.port == -1 && url.userInfo == null && url.ref == null &&
        url.path == "/heighxomium/repo.001/refs/heads/main/ruff.toml" &&
        (url.query == null || Regex("token=[A-Za-z0-9_-]+").matches(url.query))
} catch (_: Exception) {
    false
}

/** Fetch into app-private cache, never following redirects with a credential-bearing URL. */
internal fun downloadRawTest(value: String, target: File, log: (String) -> Unit) {
    require(isRawTestUrl(value)) { "Invalid URL" }
    val connection = URL(value).openConnection() as HttpURLConnection
    val temporary = File(target.parentFile, target.name + ".part")
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("Accept", "application/octet-stream")
        log("Connecting to GitHub raw file…")
        val status = connection.responseCode
        log("HTTP $status")
        if (status !in 200..299) {
            log("Download failed. The link may have expired or access may be denied.")
            return
        }
        var total = 0L
        connection.inputStream.use { input ->
            temporary.outputStream().use { output ->
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_TEST_BYTES) throw IllegalStateException("File exceeds the 1 MiB test limit.")
                    output.write(buffer, 0, count)
                }
            }
        }
        if (!temporary.renameTo(target)) throw IllegalStateException("Could not save the downloaded file.")
        log("Downloaded $total bytes to app-private cache (raw-test-ruff.toml).")
        log("Test only: datasets were not changed.")
    } finally {
        temporary.delete()
        connection.disconnect()
    }
}

@Composable
internal fun RawDownloadTestCard() {
    // Deliberately not rememberSaveable: temporary access links must not be persisted.
    var url by remember { mutableStateOf(RAW_TEST_URL) }
    var running by remember { mutableStateOf(false) }
    val lines = remember { mutableStateListOf<String>() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    AppCard(modifier = Modifier.testTag("settings_raw_download_test")) {
        Text("GitHub raw download test", style = MaterialTheme.typography.titleMedium)
        Text(
            "Paste the complete temporary raw URL for ruff.toml. The link is kept in memory only; its token is not shown in the log. This test does not update datasets.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Raw file URL") },
            modifier = Modifier.fillMaxWidth().testTag("settings_raw_test_url"),
            singleLine = true,
            enabled = !running
        )
        AppButton(
            onClick = {
                val requestedUrl = url.trim()
                lines.clear()
                if (!isRawTestUrl(requestedUrl)) {
                    lines.add("Invalid URL. Use the GitHub raw link for this ruff.toml file.")
                } else {
                    scope.launch {
                        running = true
                        try {
                            withContext(Dispatchers.IO) {
                                downloadRawTest(requestedUrl, File(context.cacheDir, "raw-test-ruff.toml")) { line ->
                                    // The test emits only fixed messages, status and byte count, never the URL.
                                    kotlinx.coroutines.runBlocking(Dispatchers.Main) { lines.add(line) }
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // Exception messages from networking can contain the sensitive URL.
                            lines.add("Download failed due to a network or file error.")
                        } finally {
                            running = false
                        }
                    }
                }
            },
            enabled = !running,
            loading = running,
            modifier = Modifier.testTag("settings_raw_test_button")
        ) { Text(if (running) "Downloading…" else "Test download") }
        Text("Download log", style = MaterialTheme.typography.labelLarge)
        Text(
            text = if (lines.isEmpty()) "No test run yet." else lines.joinToString("\n"),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth().testTag("settings_raw_test_log")
        )
    }
}
