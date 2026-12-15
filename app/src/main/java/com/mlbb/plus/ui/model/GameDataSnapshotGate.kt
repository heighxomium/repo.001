package com.mlbb.plus.ui.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The dataset snapshot as a screen is allowed to see it.
 *
 * While the session is locked the app must not *hold* dataset data in the composition, so the
 * gate hands out [EmptyGameDataSnapshot] -- the same empty value the app already uses before a
 * load -- rather than the real one plus a flag. A screen therefore cannot render a stale count, a
 * hero card, a guide or a detail callback even if it forgets to check a boolean.
 *
 * [mayRenderDatasetContent] exists for the two allowed screens (Home, Settings) to choose their
 * full or reduced layout. When false, everything reachable through [snapshot] is empty.
 */
internal class GameDataSnapshotGate(private val source: () -> GameDataSnapshot) {
    /**
     * The lock, as observable state: a composition that read the gate while it was locked has to
     * be invalidated when the approval lands, or it keeps rendering the empty snapshot it was
     * handed. [source] must be observable for the same reason -- [AssetGameDataRepository] publishes
     * through Compose state, and the load it publishes finishes after this flag flips.
     */
    private var unlockedState by mutableStateOf(false)

    /** Called from the access observer whenever the verified state changes. */
    fun setUnlocked(value: Boolean) {
        unlockedState = value
    }

    fun mayRenderDatasetContent(): Boolean = unlockedState

    /** The snapshot a destination may compose. Empty while locked; live while approved. */
    fun snapshotForComposition(): GameDataSnapshot =
        if (unlockedState) source() else EmptyGameDataSnapshot

    /** The live snapshot, only for code that has already proven it is allowed to use it. */
    fun liveSnapshot(): GameDataSnapshot = source()
}
