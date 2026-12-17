package com.mlbb.plus.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.mlbb.plus.ui.model.GameDataAppStateProvider
import com.mlbb.plus.ui.model.GameDataSummary
import com.mlbb.plus.ui.model.GuideFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** Unit tests for [AppViewModelFactory]. */
class AppViewModelFactoryTest {

    private val provider = object : GameDataAppStateProvider {
        override fun currentSummary() = GameDataSummary(
            isLoaded = true,
            heroCount = 1,
            itemCount = 1,
            patchVersion = "2.2.23"
        )

        override fun currentGuides(): Map<String, GuideFile> = emptyMap()
    }

    private class OtherViewModel : ViewModel()

    @Test
    fun createsAppViewModelWithInjectedProvider() {
        val factory = AppViewModelFactory(provider)
        val viewModel = factory.create(AppViewModel::class.java)

        assertNotNull(viewModel)
        assertEquals("2.2.23", viewModel.uiState.value.patchVersion)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownViewModelClass() {
        AppViewModelFactory(provider).create(OtherViewModel::class.java)
    }
}
