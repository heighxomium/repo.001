package com.mlbb.plus.ui.model.access

import com.mlbb.plus.ui.state.DatasetAccessUiState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * How long a boot broadcast may wait for the access stack's first answer.
 *
 * A `BOOT_COMPLETED` receiver gets roughly ten seconds of process time (`goAsync` extends the
 * broadcast window, it does not remove it), so this leaves margin for the start that follows.
 */
internal const val BOOT_APPROVAL_TIMEOUT_MILLIS = 8_000L

/**
 * Waits, for at most [timeoutMillis], until the access stack stops saying `CHECKING`.
 *
 * A boot start used to ask [DatasetRuntime.isApprovedNow] once and give up (P2.01). On a cold
 * process that question is always answered "no": the coordinator starts locked and the saved
 * session's approval is re-verified over the network afterwards, so the receiver exited before the
 * answer it was waiting for existed and "Auto start from background" never ran from a boot.
 *
 * The wait is deliberately bounded and pessimistic: a timeout returns false, which is the locked
 * decision. Nothing here starts a service on a maybe -- only an `APPROVED` phase does.
 */
internal suspend fun awaitApprovalDecision(
    states: StateFlow<DatasetAccessUiState>,
    timeoutMillis: Long = BOOT_APPROVAL_TIMEOUT_MILLIS
): Boolean {
    val answer = withTimeoutOrNull(timeoutMillis) {
        states.first { it.phase != DatasetAccessUiState.Phase.CHECKING }
    } ?: return false
    return answer.permitsProtectedContent
}
