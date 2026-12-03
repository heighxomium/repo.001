package com.mlbb.plus.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.mlbb.plus.ui.model.GameData
import com.mlbb.plus.ui.model.GameDataCredits
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

// The game-data update flow: the bundled catalogue has to stay the fallback, a
// download may only be installed when it validates, and the installed set may never
// be half updated.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GameDataUpdateTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        // Every test starts with an empty download store.
        File(context.filesDir, "game_data").deleteRecursively()
        GameDataOverlay.refresh(context)
        GameData.reload(context)
    }

    @After
    fun tearDown() {
        // The store and the catalogue are shared inside the test JVM: put the bundled
        // data back so the other test classes see the catalogue the APK ships.
        File(context.filesDir, "game_data").deleteRecursively()
        GameDataOverlay.refresh(context)
        GameData.reload(context)
    }

    @Test
    fun `the bundled catalogue is what the app reads without a download`() {
        assertTrue("Expected bundled heroes", GameData.heroes.isNotEmpty())
        assertTrue("Expected bundled items", GameData.items.isNotEmpty())
        assertEquals("2.2.23", GameData.patchNotes.shortVersion)
        assertNull(GameDataOverlay.installedFile(context, GameDataFiles.HEROES))
    }

    @Test
    fun `an update installs the downloaded files and the app reads them`() {
        val source = FakeSource(
            mapOf(
                GameDataFiles.HEROES to heroesWithVersion("2.2.24-tier-2026-12-04").toByteArray(),
                GameDataFiles.ITEMS to itemsWithVersion("2.2.24-buildtree-2026-12-04").toByteArray(),
                GameDataFiles.PATCH_NOTES to notesWithVersion("2.2.24").toByteArray()
            )
        )

        val result = GameDataUpdater(context, source).update()

        assertTrue("The update should have succeeded: $result", result is GameDataUpdateResult.Success)
        assertEquals(3, (result as GameDataUpdateResult.Success).updated.size)
        assertEquals("2.2.24", GameData.patchNotes.shortVersion)
        assertNotNull(GameDataOverlay.installedFile(context, GameDataFiles.HEROES))
        assertNotNull(GameDataOverlay.installedFile(context, GameDataFiles.ITEMS))
        assertNotNull(GameDataOverlay.installedFile(context, GameDataFiles.PATCH_NOTES))
    }

    @Test
    fun `a file that fails validation is never installed`() {
        val source = FakeSource(mapOf(GameDataFiles.HEROES to "{ not json".toByteArray()))

        val result = GameDataUpdater(context, source).update()

        assertTrue("A broken file must not be installed", result is GameDataUpdateResult.Failed)
        assertNull(GameDataOverlay.installedFile(context, GameDataFiles.HEROES))
        assertTrue("The bundled catalogue has to keep working", GameData.heroes.isNotEmpty())
    }

    @Test
    fun `one broken file keeps the whole set out`() {
        val source = FakeSource(
            mapOf(
                GameDataFiles.HEROES to heroesWithVersion("2.2.24-tier-2026-12-04").toByteArray(),
                GameDataFiles.ITEMS to "{ not json".toByteArray()
            )
        )

        val result = GameDataUpdater(context, source).update()

        assertTrue("The update is all or nothing", result is GameDataUpdateResult.Failed)
        assertNull(GameDataOverlay.installedFile(context, GameDataFiles.HEROES))
        assertNull(GameDataOverlay.installedFile(context, GameDataFiles.ITEMS))
        assertEquals("2.2.23", GameData.patchNotes.shortVersion)
    }

    @Test
    fun `a catalogue that mixes patches is refused`() {
        // heroes.json moves to the next patch while items.json stays on the old one.
        val source = FakeSource(
            mapOf(GameDataFiles.HEROES to heroesWithVersion("2.2.24-tier-2026-12-04").toByteArray())
        )

        val result = GameDataUpdater(context, source).update()

        assertTrue("A catalogue that mixes patches must not be installed", result is GameDataUpdateResult.Failed)
        assertNull(GameDataOverlay.installedFile(context, GameDataFiles.HEROES))
        assertEquals("2.2.23", GameData.patchNotes.shortVersion)
    }

    @Test
    fun `only the files that changed are downloaded`() {
        val bundled = GameDataOverlay.bundledEntry(context, GameDataFiles.HEROES)
        assertNotNull("The bundled catalogue has to be readable", bundled)
        val source = FakeSource(
            files = mapOf(
                GameDataFiles.HEROES to context.assets.open(GameDataFiles.HEROES).use { it.readBytes() }
            ),
            shas = mapOf(GameDataFiles.HEROES to bundled!!.sha)
        )

        val result = GameDataUpdater(context, source).update()

        assertTrue("Nothing changed, so nothing had to be downloaded", result is GameDataUpdateResult.Success)
        assertEquals(0, source.downloads)
        assertNull(GameDataOverlay.installedFile(context, GameDataFiles.HEROES))
    }

    @Test
    fun `a downloaded file wins over the bundled one and the bundle is the fallback`() {
        val source = FakeSource(
            mapOf(
                GameDataFiles.HEROES to heroesWithVersion("2.2.24-tier-2026-12-04").toByteArray(),
                GameDataFiles.ITEMS to itemsWithVersion("2.2.24-buildtree-2026-12-04").toByteArray(),
                GameDataFiles.PATCH_NOTES to notesWithVersion("2.2.24").toByteArray()
            )
        )
        GameDataUpdater(context, source).update()
        assertEquals("2.2.24", GameData.patchNotes.shortVersion)

        // The download wins: the app reads the file that was installed.
        assertEquals("Downloaded summary", GameData.patchNotes.originalServer.summary)

        // The download disappears: the app falls back to the catalogue in the APK.
        val installed = GameDataOverlay.installedFile(context, GameDataFiles.PATCH_NOTES)!!
        assertTrue("The installed file could not be removed", installed.delete())
        GameData.reload(context)

        // The bundled notes are back. The patch number is not the proof here:
        // heroes.json is the authoritative patch manifest, so the version comes from
        // the heroes file. The content of the notes is what shows which file was read.
        assertEquals(bundledSummary(), GameData.patchNotes.originalServer.summary)
        assertTrue(GameData.heroes.isNotEmpty())
    }

    @Test
    fun `the status follows the patch and not the latest flag`() {
        val files = GameDataStatus.files(context)
        val cataloguePatch = GameDataOverlay.cataloguePatch(context)

        val heroes = files.first { it.name == GameDataFiles.HEROES }
        assertEquals(GameDataFileState.CURRENT, heroes.state)
        assertFalse("The bundled file is not a download", heroes.downloaded)

        // The bundled roam guide claims to be the latest one and still describes an
        // older patch: the status has to say so.
        val roam = files.first { it.name == "roam_guide.json" }
        val expected = if (roam.patch == cataloguePatch) {
            GameDataFileState.CURRENT
        } else {
            GameDataFileState.OUTDATED_PATCH
        }
        assertEquals(expected, roam.state)
    }

    @Test
    fun `a file the last check could not read is shown as failed`() {
        val source = FakeSource(
            mapOf(
                GameDataFiles.HEROES to heroesWithVersion("2.2.24-tier-2026-12-04").toByteArray(),
                GameDataFiles.ITEMS to "{ not json".toByteArray()
            )
        )

        assertTrue(GameDataUpdater(context, source).update() is GameDataUpdateResult.Failed)

        val files = GameDataStatus.files(context)
        assertEquals(GameDataFileState.FAILED, files.first { it.name == GameDataFiles.ITEMS }.state)
        assertTrue(
            "The other files are not the ones that failed",
            files.first { it.name == GameDataFiles.HEROES }.state != GameDataFileState.FAILED
        )

        // A run that works clears the failure. The catalogue has to move together:
        // heroes, items and the patch notes all describe the same patch.
        val good = FakeSource(
            mapOf(
                GameDataFiles.HEROES to heroesWithVersion("2.2.24-tier-2026-12-04").toByteArray(),
                GameDataFiles.ITEMS to itemsWithVersion("2.2.24-buildtree-2026-12-04").toByteArray(),
                GameDataFiles.PATCH_NOTES to notesWithVersion("2.2.24").toByteArray()
            )
        )
        assertTrue(GameDataUpdater(context, good).update() is GameDataUpdateResult.Success)
        assertTrue(
            "The failure has to be cleared",
            GameDataStatus.files(context).none { it.state == GameDataFileState.FAILED }
        )
    }

    @Test
    fun `the validator refuses a file that is not the expected shape`() {
        assertTrue(GameDataValidator.validate(GameDataFiles.HEROES, "not json") is GameDataValidation.Invalid)
        assertTrue(GameDataValidator.validate(GameDataFiles.HEROES, "{\"heroes\": []}") is GameDataValidation.Invalid)
        assertTrue(GameDataValidator.validate(GameDataFiles.ITEMS, "{}") is GameDataValidation.Invalid)
        assertTrue(GameDataValidator.validate(GameDataFiles.PATCH_NOTES, "{}") is GameDataValidation.Invalid)
        assertTrue(GameDataValidator.validate("roam_guide.json", "{\"roles\": []}") is GameDataValidation.Invalid)

        GameDataFiles.ALL.forEach { name ->
            val bundled = context.assets.open(name).bufferedReader().use { it.readText() }
            assertTrue(
                "The bundled $name has to pass validation",
                GameDataValidator.validate(name, bundled) is GameDataValidation.Valid
            )
        }
    }

    @Test
    fun `the credit and the non affiliation line are the required wording`() {
        assertEquals("Data from Rone Arena API. Game data © Moonton.", GameDataCredits.ATTRIBUTION)
        assertEquals(
            "MLBB Plus is an independent fan project. It is not affiliated with, " +
                "endorsed by, or sponsored by Moonton or Rone Arena.",
            GameDataCredits.NON_AFFILIATION
        )
    }

    @Test
    fun `versions compare on their patch number`() {
        assertEquals("2.2.23", GameDataVersion.bareVersion("2.2.23-tier-2026-12-03"))
        assertTrue(GameDataVersion.isNewer("2.2.24", "2.2.23"))
        assertFalse(GameDataVersion.isNewer("2.2.16a", "2.2.23"))
        assertTrue(GameDataVersion.isSame("2.2.16a", "2.2.16a"))
        assertTrue(GameDataVersion.isNewer("2.2.16a", "2.2.16"))
    }

    // ---------- helpers ----------

    private fun bundledRoot(name: String): JSONObject =
        JSONObject(context.assets.open(name).bufferedReader().use { it.readText() })

    private fun heroesWithVersion(version: String): String =
        bundledRoot(GameDataFiles.HEROES).apply { put("version", version) }.toString()

    private fun itemsWithVersion(version: String): String =
        bundledRoot(GameDataFiles.ITEMS).apply { put("version", version) }.toString()

    private fun notesWithVersion(version: String, summary: String = "Downloaded summary"): String =
        bundledRoot(GameDataFiles.PATCH_NOTES).apply {
            put("version", version)
            put("summary", summary)
        }.toString()

    /** The summary of the bundled patch notes: what the app has to fall back to. */
    private fun bundledSummary(): String =
        bundledRoot(GameDataFiles.PATCH_NOTES).optString("summary")

    /** A source that publishes the given files and counts the downloads. */
    private class FakeSource(
        private val files: Map<String, ByteArray>,
        private val shas: Map<String, String> = emptyMap()
    ) : GameDataSource {

        var downloads = 0
            private set

        override fun manifest(): List<RemoteGameDataFile> = files.map { (name, bytes) ->
            RemoteGameDataFile(
                name = name,
                sha = shas[name] ?: GameDataOverlay.gitBlobSha(bytes),
                size = bytes.size.toLong()
            )
        }

        override fun download(file: RemoteGameDataFile): ByteArray {
            downloads++
            return files.getValue(file.name)
        }
    }
}
