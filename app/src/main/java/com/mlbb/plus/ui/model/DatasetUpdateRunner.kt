package com.mlbb.plus.ui.model

import android.content.Context
import com.mlbb.plus.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How many log lines one run keeps: a long session must not grow the list without limit. */
internal const val MAX_DATASET_LOG_LINES = 120

/**
 * Everything the GAME DATASETS card shows about a download, owned outside the card.
 *
 * [lines] is the run in progress (capped at [MAX_DATASET_LOG_LINES]); [statuses] is what the run
 * read back after installing, so the version rows are right the moment it finishes.
 */
data class DatasetUpdateState(
    val running: Boolean = false,
    val succeeded: Boolean = false,
    val message: String? = null,
    val lines: List<DatasetLogLine> = emptyList(),
    val statuses: List<DatasetVersionStatus> = emptyList()
)

/**
 * Runs one dataset download to completion, wherever the user goes while it runs.
 *
 * The download used to be launched from `rememberCoroutineScope()` inside the Settings card, which
 * ties the coroutine to a *composition*: switching to Home or Heroes disposes the Settings
 * destination, the scope is cancelled, and the install -- which the server had already answered and
 * whose files were already moving -- died with it. The card is a view of this object now, and the
 * object outlives every screen, so navigation cannot cancel a download the user asked for.
 *
 * What it deliberately does *not* do: keep running after the process dies (a cancelled download
 * leaves the previous installed generation in place, which is the same state as before the tap).
 *
 * [update] is the seam: production passes [DatasetUpdater.updateAll], a test passes a fake, so the
 * state machine is testable without a server or an APK's worth of fixture files.
 */
internal class DatasetUpdateController(
    private val scope: CoroutineScope,
    private val update: suspend (Context, suspend (DatasetLogLine) -> Unit) -> List<DatasetVersionStatus>,
    private val maxLines: Int = MAX_DATASET_LOG_LINES
) {
    private val _state = MutableStateFlow(DatasetUpdateState())
    val state: StateFlow<DatasetUpdateState> = _state.asStateFlow()

    /**
     * Start a run, or do nothing if one is already in flight.
     *
     * Idempotent on purpose: the button is disabled while [DatasetUpdateState.running], but a
     * double tap on a slow frame, or a second screen calling in, must not start a second install
     * over the top of the first. Two runs would stage two generations and race the pointer.
     */
    fun start(context: Context) {
        val appContext = context.applicationContext
        val starting = appContext.getString(R.string.dataset_update_starting)
        val next = DatasetUpdateState(running = true, message = starting)
        while (true) {
            val current = _state.value
            if (current.running) return
            if (_state.compareAndSet(current, next)) break
        }
        scope.launch {
            try {
                val statuses = update(appContext) { line -> append(line) }
                _state.update {
                    it.copy(
                        running = false,
                        succeeded = true,
                        message = appContext.getString(R.string.dataset_update_done),
                        statuses = statuses
                    )
                }
            } catch (cancelled: CancellationException) {
                // The controller's scope is never cancelled in production; a cancelled run must
                // still not claim success, and it must not swallow the cancellation.
                _state.update { it.copy(running = false, succeeded = false, message = null) }
                throw cancelled
            } catch (error: Exception) {
                // The reason is the updater's own sentence (a refused access, a failed file, a
                // verification mismatch). It never carries a token, a header or a URL: those are
                // not in `InstallProgress` at all.
                val reason = error.message.orEmpty().ifBlank {
                    appContext.getString(R.string.dataset_update_error_unknown)
                }
                append(
                    DatasetLogLine(
                        text = reason,
                        level = DatasetLogLine.Level.ERROR
                    )
                )
                _state.update {
                    it.copy(
                        running = false,
                        succeeded = false,
                        message = appContext.getString(R.string.dataset_update_failed, reason)
                    )
                }
            }
        }
    }

    /** Drop the "apply it now" offer once the user has applied the generation (or dismissed it). */
    fun clearResult() {
        _state.update { if (it.running) it else it.copy(succeeded = false, message = null) }
    }

    /** Append one line, dropping the oldest past [maxLines]. Called from the updater's own threads. */
    private fun append(line: DatasetLogLine) {
        _state.update { current ->
            val kept = if (current.lines.size >= maxLines) {
                current.lines.drop(current.lines.size - maxLines + 1)
            } else {
                current.lines
            }
            current.copy(lines = kept + line)
        }
    }
}

/**
 * The process-wide download, and the one instance the GAME DATASETS card talks to.
 *
 * A `SupervisorJob` on its own scope: a failed run leaves the object usable for the next tap, and
 * the scope has no owner that a navigation event could cancel. It is deliberately not tied to a
 * ViewModel either -- the Settings card is not the only surface that could start an update, and a
 * ViewModel scoped to a destination would have the same lifetime bug in a different place.
 */
object DatasetUpdateRunner {
    private val controller = DatasetUpdateController(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        update = { context, onLog -> DatasetUpdater.updateAll(context, onLog) }
    )

    val state: StateFlow<DatasetUpdateState> = controller.state

    fun start(context: Context) = controller.start(context)

    fun clearResult() = controller.clearResult()
}
