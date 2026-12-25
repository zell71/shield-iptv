package io.github.zell71.shieldiptv.data.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DebouncerTest {
    @Test fun waitsForQuiet() = runTest {
        var runs = 0
        val d = Debouncer(this, 60_000) { runs++ }
        repeat(3) { d.poke(); advanceTimeBy(50_000) }
        assertEquals(0, runs)
        advanceTimeBy(60_001)
        assertEquals(1, runs)
    }

    @Test fun aChangeWhileItRunsDoesNotStopIt() = runTest {
        val finish = CompletableDeferred<Unit>()
        var finished = 0
        val d = Debouncer(this, 60_000) { finish.await(); finished++ }
        d.poke()
        advanceTimeBy(60_001)
        // The sync's own writes land here.
        d.poke()
        finish.complete(Unit)
        runCurrent()
        assertEquals(1, finished)
        d.cancel()
    }

    @Test fun cancellingStopsTheWait() = runTest {
        var ran = false
        val d = Debouncer(this, 60_000) { ran = true }
        d.poke()
        d.cancel()
        advanceTimeBy(120_000)
        assertTrue(!ran)
    }
}
