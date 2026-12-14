package com.mlbb.plus.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.R
import com.mlbb.plus.security.IntegritySignal
import com.mlbb.plus.security.SignerKind
import com.mlbb.plus.ui.model.GameDataSummary
import com.mlbb.plus.ui.model.GameDataSnapshot
import com.mlbb.plus.ui.model.GuideFile
import com.mlbb.plus.ui.model.GuideType
import com.mlbb.plus.ui.model.GameDataAppStateProvider
import com.mlbb.plus.ui.model.asAppStateProvider
import com.mlbb.plus.ui.model.loadBundledSnapshot
import com.mlbb.plus.ui.model.RoleTypes
import com.mlbb.plus.ui.navigation.AppRoute
import com.mlbb.plus.ui.navigation.AppTab
import com.mlbb.plus.ui.navigation.toRoute
import com.mlbb.plus.ui.screens.signalLabelRes
import com.mlbb.plus.ui.screens.signerLineRes
import com.mlbb.plus.ui.viewmodel.AppViewModel
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric 4.18 runs SDK 36 only on a Java 21+ runtime, but the build and CI use JDK 17.
// SDK 35 keeps the test on JDK 17; it does not change the app's targetSdk (36).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppStateAndNavigationTest {

    private lateinit var context: Context
    private lateinit var dataSnapshot: GameDataSnapshot

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(AppViewModel.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        dataSnapshot = loadBundledSnapshot(context)
    }

    @Test
    fun `app resources and bundled game data load cleanly`() {
        assertEquals("MLBB Plus", context.getString(R.string.app_name))
        assertTrue("Expected bundled heroes", dataSnapshot.heroes.isNotEmpty())
        assertTrue("Expected bundled items", dataSnapshot.items.isNotEmpty())
        assertTrue("Expected patch version", dataSnapshot.patchNotes.shortVersion.isNotBlank())
        RoleTypes.roles.forEach { role ->
            assertTrue(
                "Expected guide types for $role",
                RoleTypes.typesFor(role, dataSnapshot.guides).isNotEmpty()
            )
        }
    }

    @Test
    fun `role type helpers use the supplied guide data`() {
        val guides = mapOf(
            "Roam" to GuideFile(
                role = "Roam",
                assetName = "test_roam_guide.json",
                types = listOf(GuideType(id = "test_type", label = "Test Type - Details"))
            )
        )

        assertEquals(listOf("test_type"), RoleTypes.typesFor("Roam", guides))
        assertEquals("Test Type", RoleTypes.labelFor("Roam", "test_type", guides))
        assertEquals("test_type", RoleTypes.defaultTypeFor("Roam", guides))
        assertTrue(RoleTypes.typesFor("Jungle", guides).isEmpty())
    }

    @Test
    fun `viewModel validates role selections against its injected guide data`() {
        val guides = mapOf(
            "Roam" to GuideFile(
                role = "Roam",
                assetName = "test_roam_guide.json",
                types = listOf(GuideType(id = "injected_type", label = "Injected Type"))
            )
        )
        val provider = object : GameDataAppStateProvider {
            override fun currentSummary() = GameDataSummary(false, 0, 0, "")
            override fun currentGuides() = guides
        }
        val viewModel = AppViewModel(appStateDataProvider = provider)

        assertEquals("injected_type", viewModel.uiState.value.selectedRoleType)
        viewModel.selectRoleType("invalid_type")
        assertEquals("injected_type", viewModel.uiState.value.selectedRoleType)
        viewModel.selectRole("Jungle")
        assertEquals("", viewModel.uiState.value.selectedRoleType)
    }

    @Test
    fun `viewModel reads and refreshes its data summary through an injected provider`() {
        var summary = GameDataSummary(
            isLoaded = false,
            heroCount = 0,
            itemCount = 0,
            patchVersion = ""
        )
        val provider = object : GameDataAppStateProvider {
            override fun currentSummary() = summary
            override fun currentGuides() = dataSnapshot.guides
        }
        val viewModel = AppViewModel(appStateDataProvider = provider)

        assertFalse(viewModel.uiState.value.isDataReady)
        assertEquals(0, viewModel.uiState.value.heroCount)

        summary = GameDataSummary(
            isLoaded = true,
            heroCount = 133,
            itemCount = 101,
            patchVersion = "2.2.23"
        )
        viewModel.refreshDataState()

        assertTrue(viewModel.uiState.value.isDataReady)
        assertEquals(133, viewModel.uiState.value.heroCount)
        assertEquals(101, viewModel.uiState.value.itemCount)
        assertEquals("2.2.23", viewModel.uiState.value.patchVersion)
    }

    @Test
    fun `viewModel persists role playstyle and auto start preference`() {
        val viewModel = AppViewModel(appStateDataProvider = dataSnapshot.asAppStateProvider())
        viewModel.loadPreferences(context)
        assertEquals("Roam", viewModel.uiState.value.selectedRole)
        assertFalse(viewModel.uiState.value.autoStartLastRole)

        val jungleTypes = RoleTypes.typesFor("Jungle", dataSnapshot.guides)
        val targetType = jungleTypes.last()
        viewModel.selectRole("Jungle", context)
        viewModel.selectRoleType(targetType, context)
        viewModel.setAutoStartLastRole(true, context)

        val restored = AppViewModel(appStateDataProvider = dataSnapshot.asAppStateProvider())
        restored.loadPreferences(context)
        assertEquals("Jungle", restored.uiState.value.selectedRole)
        assertEquals(targetType, restored.uiState.value.selectedRoleType)
        assertTrue(restored.uiState.value.autoStartLastRole)
    }

    @Test
    fun `a saved playstyle survives a cold start and is validated once the guides arrive`() {
        // P2.03: on a cold start the preferences are read before the dataset exists, so there is
        // nothing to validate the remembered archetype against. It used to collapse to "" and stay
        // that way until the user re-picked one -- Home showed the blank sentinel and the overlay
        // opened the wrong archetype -- because nothing re-ran the validation when the data landed.
        context.getSharedPreferences(AppViewModel.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(AppViewModel.KEY_LAST_ROLE, "Roam")
            .putString(AppViewModel.KEY_LAST_ROLE_TYPE, "initiator")
            .commit()

        var guides: Map<String, GuideFile> = emptyMap()
        val provider = object : GameDataAppStateProvider {
            override fun currentSummary() = GameDataSummary(guides.isNotEmpty(), 0, 0, "")
            override fun currentGuides() = guides
        }
        val viewModel = AppViewModel(appStateDataProvider = provider)

        viewModel.loadPreferences(context)
        assertEquals(
            "an unvalidatable saved archetype must be kept, not blanked",
            "initiator",
            viewModel.uiState.value.selectedRoleType
        )

        guides = mapOf(
            "Roam" to GuideFile(
                role = "Roam",
                assetName = "test_roam_guide.json",
                types = listOf(
                    GuideType(id = "initiator", label = "Initiator"),
                    GuideType(id = "support", label = "Support")
                )
            )
        )
        viewModel.refreshDataState()
        assertEquals(
            "the remembered archetype wins once it can be checked",
            "initiator",
            viewModel.uiState.value.selectedRoleType
        )
    }

    @Test
    fun `a saved archetype the guides do not contain is replaced when they arrive`() {
        context.getSharedPreferences(AppViewModel.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(AppViewModel.KEY_LAST_ROLE, "Roam")
            .putString(AppViewModel.KEY_LAST_ROLE_TYPE, "retired_archetype")
            .commit()

        var guides: Map<String, GuideFile> = emptyMap()
        val provider = object : GameDataAppStateProvider {
            override fun currentSummary() = GameDataSummary(guides.isNotEmpty(), 0, 0, "")
            override fun currentGuides() = guides
        }
        val viewModel = AppViewModel(appStateDataProvider = provider)
        viewModel.loadPreferences(context)

        guides = mapOf(
            "Roam" to GuideFile(
                role = "Roam",
                assetName = "test_roam_guide.json",
                types = listOf(GuideType(id = "support", label = "Support"))
            )
        )
        viewModel.refreshDataState()
        assertEquals(
            "a value the new generation does not carry still falls back to its first archetype",
            "support",
            viewModel.uiState.value.selectedRoleType
        )
    }

    @Test
    fun `viewModel falls back safely for unknown persisted role or type`() {
        context.getSharedPreferences(AppViewModel.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(AppViewModel.KEY_LAST_ROLE, "InvalidLane")
            .putString(AppViewModel.KEY_LAST_ROLE_TYPE, "InvalidType")
            .commit()

        val viewModel = AppViewModel(appStateDataProvider = dataSnapshot.asAppStateProvider())
        viewModel.loadPreferences(context)
        assertEquals("Roam", viewModel.uiState.value.selectedRole)
        assertEquals(
            RoleTypes.defaultTypeFor("Roam", dataSnapshot.guides),
            viewModel.uiState.value.selectedRoleType
        )

        viewModel.selectRole("Mid", context)
        assertEquals("Mid", viewModel.uiState.value.selectedRole)
        assertTrue(viewModel.uiState.value.selectedRoleType in RoleTypes.typesFor("Mid", dataSnapshot.guides))
    }

    @Test
    fun `top level navigation labels resolve from string resources`() {
        assertEquals(
            listOf("Home", "Heroes", "Items", "Patch", "Settings"),
            AppTab.entries.map { context.getString(it.labelRes) }
        )
    }

    @Test
    fun `type safe navigation routes round trip through kotlinx serialization`() {
        val json = Json
        assertEquals(
            AppRoute.HomeRoute,
            json.decodeFromString<AppRoute.HomeRoute>(json.encodeToString(AppRoute.HomeRoute))
        )
        assertEquals(
            AppRoute.HeroesRoute,
            json.decodeFromString<AppRoute.HeroesRoute>(json.encodeToString(AppRoute.HeroesRoute))
        )
        val heroDetail = AppRoute.HeroDetailRoute(heroId = 42)
        assertEquals(
            heroDetail,
            json.decodeFromString<AppRoute.HeroDetailRoute>(json.encodeToString(heroDetail))
        )
        assertEquals(
            AppRoute.ItemsRoute,
            json.decodeFromString<AppRoute.ItemsRoute>(json.encodeToString(AppRoute.ItemsRoute))
        )
        val itemDetail = AppRoute.ItemDetailRoute(itemId = 105)
        assertEquals(
            itemDetail,
            json.decodeFromString<AppRoute.ItemDetailRoute>(json.encodeToString(itemDetail))
        )
        assertEquals(
            AppRoute.PatchRoute,
            json.decodeFromString<AppRoute.PatchRoute>(json.encodeToString(AppRoute.PatchRoute))
        )
        assertEquals(
            AppRoute.SettingsRoute,
            json.decodeFromString<AppRoute.SettingsRoute>(json.encodeToString(AppRoute.SettingsRoute))
        )
        assertEquals(
            AppRoute.KnowledgeBaseRoute,
            json.decodeFromString<AppRoute.KnowledgeBaseRoute>(json.encodeToString(AppRoute.KnowledgeBaseRoute))
        )

        val mappedTabRoutes = AppTab.entries.map { it.toRoute() }.toSet()
        assertEquals(AppTab.entries.size, mappedTabRoutes.size)
    }

    @Test
    fun `security card explains every signer and signal`() {
        // The Settings card maps enums to one-line copy in strings.xml (P3.06); an unmapped value
        // is a compile error in the `when`, but an unshipped resource would still reach the user.
        assertEquals(
            "Signed with the committed test key (app/keystore) — testing and sideloading only.",
            context.getString(signerLineRes(SignerKind.TEST_KEY))
        )
        SignerKind.entries.forEach { signer ->
            assertTrue("no copy for $signer", context.getString(signerLineRes(signer)).isNotBlank())
        }
        // A re-signed copy must read as tampering, not as a key label the user has to interpret.
        assertTrue(context.getString(signerLineRes(SignerKind.SIGNING_KEY_MISMATCH)).contains("modified copy"))
        IntegritySignal.entries.forEach { signal ->
            assertTrue("no label for $signal", context.getString(signalLabelRes(signal)).isNotBlank())
        }
        assertTrue(context.getString(signerLineRes(null)).isNotBlank())
    }
}
