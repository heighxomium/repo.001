package com.mlbb.plus.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.mlbb.plus.LogSource
import com.mlbb.plus.ui.screens.DiagnosticsScreen
import com.mlbb.plus.ui.theme.AppUiTheme

/**
 * The "MLBB Plus Logs" launcher entry. It opens the Diagnostics screen directly, without the
 * main navigation, so the logs can be read even when the main screens cannot be reached. It
 * opens on the previous run, which is where a crash is recorded.
 */
class DiagnosticsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppUiTheme {
                DiagnosticsScreen(
                    initialSource = LogSource.PREVIOUS_RUN,
                    onBack = { finish() }
                )
            }
        }
    }
}
