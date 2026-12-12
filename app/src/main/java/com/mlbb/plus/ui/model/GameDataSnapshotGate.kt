package com.mlbb.plus.ui.model

/**
 * The dataset snapshot as a screen is allowed to see it.
 *
 * While the session is locked the app must not *hold* dataset data in the composition, so the
 * gate hands out [GameDataSnapshot.empty] -- the same empty value the app already uses before a
 * load -- rather than the real one plus a flag. A screen therefore cannot render a stale count, a
 * hero card, a guide or a detail callback even if it forgets to check a boolean.
 *
 * [mayRenderDatasetContent] exists for the two allowed screens (Home, Settings) to choose their
 * full or reduced layout. When false, everything reachable through [snapshot] is empty.
 */
internal class GameDataSnapshotGate(private val source: () -> GameDataSnapshot) {
    @Volatile
    private var unlocked = false

    /** Called from the access observer whenever the verified state changes. */
    fun setUnlocked(value: Boolean) {
        unlocked = value
    }

    fun mayRenderDatasetContent(): Boolean = unlocked

    /** The snapshot a destination may compose. Empty while locked; live while approved. */
    fun snapshotForComposition(): GameDataSnapshot =
        if (unlocked) source() else GameDataSnapshot.empty

    /** The live snapshot, only for code that has already proven it is allowed to use it. */
    fun liveSnapshot(): GameDataSnapshot = source()
}
