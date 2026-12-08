package com.mlbb.plus.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.mlbb.plus.ui.model.GameDataSummaryProvider

/** Activity composition point for the application ViewModel's read-only dataset dependency. */
class AppViewModelFactory(
    private val gameDataSummaryProvider: GameDataSummaryProvider
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass == AppViewModel::class.java) {
            "AppViewModelFactory can only create AppViewModel."
        }
        @Suppress("UNCHECKED_CAST")
        return AppViewModel(gameDataSummaryProvider = gameDataSummaryProvider) as T
    }
}
