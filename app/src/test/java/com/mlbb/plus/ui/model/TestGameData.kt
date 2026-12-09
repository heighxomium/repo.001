package com.mlbb.plus.ui.model

import android.content.Context

/** Loads an isolated bundled dataset for tests without going through the compatibility facade. */
internal fun loadBundledSnapshot(context: Context): GameDataSnapshot {
    val repository = AssetGameDataRepository()
    repository.load(context)
    return repository.snapshot
}

/** AppViewModel fixture backed by one captured snapshot. */
internal fun GameDataSnapshot.asAppStateProvider(): GameDataAppStateProvider {
    val snapshot = this
    return object : GameDataAppStateProvider {
        override fun currentSummary() = GameDataSummary(
            isLoaded = snapshot.isLoaded,
            heroCount = snapshot.heroes.size,
            itemCount = snapshot.items.size,
            patchVersion = snapshot.patchNotes.shortVersion
        )

        override fun currentGuides() = snapshot.guides
    }
}
