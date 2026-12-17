package com.mlbb.plus.ui.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * The state machine behind the GAME DATASETS card, which is what makes a download survive the
 * screen it was started from.
 *
 * The bug this file exists for: the card launched the download in `rememberCoroutineScope()`, so
 * switching to Home or Heroes disposed the Settings destination and cancelled the transfer
 * mid-file. The controller owns its own scope; the tests below drive it the way the app does --
 * a tap that returns immediately, a run that outlives its caller, and one run at a time.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatasetUpdateControllerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun aRunOutlivesTheCallerThatStartedIt() {
        // The tap. `start` does not suspend, so the coroutine that asks for it is irrelevant to
        // the download -- and cancelling that coroutine (which is what navigating away used to do)
        // must not touch it.
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val controller = controller { _, onLog ->
            onLog(DatasetLogLine("reading the manifest"))
            started.complete(Unit)
            release.await()
            listOf(status("heroes.json"))
        }

        val caller = CoroutineScope(Job())
        caller.launch { controller.start(context) }
        awaitUntil { started.isCompleted }
        caller.cancel()

        release.complete(Unit)
        awaitUntil { controller.state.value.succeeded }

        assertFalse(controller.state.value.running)
        assertEquals(1, controller.state.value.lines.size)
        assertEquals("heroes.json", controller.state.value.statuses.single().fileName)
    }

    @Test
    fun theLogOfARunIsInTheStateWhileItIsStillRunning() {
        // What the player sees after coming back to Settings: the lines so far, not an empty box.
        val firstLine = CompletableDeferred<Unit>()
        val controller = controller { _, onLog ->
            onLog(DatasetLogLine("1/9  catalog/heroes.json"))
            firstLine.complete(Unit)
            awaitCancellation()
        }
        controller.start(context)
        awaitUntil { firstLine.isCompleted }

        val running = controller.state.value
        assertTrue(running.running)
        assertEquals(listOf("1/9  catalog/heroes.json"), running.lines.map { it.text })
    }

    @Test
    fun aSecondTapCannotStartASecondRunOverTheTopOfTheFirst() {
        // Two concurrent installs would stage two generations and race the activation pointer.
        val calls = AtomicInteger()
        val release = CompletableDeferred<Unit>()
        val controller = controller { _, _ ->
            calls.incrementAndGet()
            release.await()
            emptyList()
        }

        controller.start(context)
        controller.start(context)
        awaitUntil { calls.get() == 1 }
        Thread.sleep(50)
        assertEquals("the second tap must be ignored", 1, calls.get())

        release.complete(Unit)
        awaitUntil { !controller.state.value.running }
        assertEquals(1, calls.get())
    }

    @Test
    fun concurrentStartCallsOnlyLaunchOneRun() {
        val calls = AtomicInteger()
        val release = CompletableDeferred<Unit>()
        val controller = controller { _, _ ->
            calls.incrementAndGet()
            release.await()
            emptyList()
        }
        val gate = java.util.concurrent.CountDownLatch(1)
        val threads = List(8) {
            Thread {
                gate.await()
                controller.start(context)
            }.also(Thread::start)
        }
        gate.countDown()
        threads.forEach { it.join(2_000) }
        awaitUntil { calls.get() == 1 }
        Thread.sleep(50)
        assertEquals("concurrent callers must not overlap runs", 1, calls.get())
        release.complete(Unit)
        awaitUntil { !controller.state.value.running }
        assertEquals(1, calls.get())
    }

    @Test
    fun aFailureKeepsTheInstalledDataAndSaysWhy() {
        val controller = controller { _, onLog ->
            onLog(DatasetLogLine("2/9  heroes/ranking.json  HTTP 503", DatasetLogLine.Level.ERROR))
            throw IllegalStateException("Dataset download failed.")
        }
        controller.start(context)
        awaitUntil { !controller.state.value.running }

        val state = controller.state.value
        assertFalse(state.succeeded)
        assertTrue("the reason must reach the player", state.message.orEmpty().contains("Dataset download failed."))
        assertTrue("and it must say the old data survived", state.message.orEmpty().contains("kept"))
        assertEquals(DatasetLogLine.Level.ERROR, state.lines.last().level)
    }

    @Test
    fun aFailureWithNoReasonStillSaysSomething() {
        val controller = controller { _, _ -> throw IllegalStateException() }
        controller.start(context)
        awaitUntil { !controller.state.value.running }

        assertTrue(controller.state.value.message.orEmpty().contains("Unknown error."))
    }

    @Test
    fun clearingTheResultDropsTheApplyOfferButNeverAMovingRun() {
        val release = CompletableDeferred<Unit>()
        val controller = controller { _, _ -> release.await(); emptyList() }
        controller.start(context)
        awaitUntil { controller.state.value.running }

        controller.clearResult()
        assertTrue("a running download is not a result to dismiss", controller.state.value.running)

        release.complete(Unit)
        awaitUntil { controller.state.value.succeeded }
        controller.clearResult()
        assertFalse(controller.state.value.succeeded)
        assertNull(controller.state.value.message)
    }

    @Test
    fun aFreshRunStartsWithAFreshLog() {
        // Two runs in a row must not grow one list: the second run's log is the second run's.
        var run = 1
        val controller = controller { _, onLog ->
            onLog(DatasetLogLine("run $run"))
            emptyList()
        }
        controller.start(context)
        awaitUntil { controller.state.value.succeeded }

        run = 2
        controller.start(context)
        awaitUntil { controller.state.value.lines.map { it.text } == listOf("run 2") }
        assertEquals(1, controller.state.value.lines.size)
    }

    private fun controller(
        update: suspend (Context, suspend (DatasetLogLine) -> Unit) -> List<DatasetVersionStatus>
    ) = DatasetUpdateController(scope = scope, update = update)

    private fun status(fileName: String) = DatasetVersionStatus(
        fileName = fileName,
        title = fileName,
        version = "1",
        updated = "2026-12-15",
        isDownloadedOverride = true
    )

    private fun awaitUntil(timeoutMillis: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(5)
        }
        fail("condition was not met within ${timeoutMillis}ms")
    }
}
