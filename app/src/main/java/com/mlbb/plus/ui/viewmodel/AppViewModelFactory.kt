package com.mlbb.plus.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.mlbb.plus.ui.model.GameDataAppStateProvider

/** Activity composition point for the ViewModel's repository-backed summary and guide metadata. */
class AppViewModelFactory(
    private val appStateDataProvider: GameDataAppStateProvider
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass == AppViewModel::class.java) {
            "AppViewModelFactory can only create AppViewModel."
        }
        @Suppress("UNCHECKED_CAST")
        return AppViewModel(appStateDataProvider = appStateDataProvider) as T
    }
}
