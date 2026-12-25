package io.github.zell71.shieldiptv.data.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs [action] once things have been quiet for [delayMs]. Each [poke] starts the wait again, but never
 * stops an action that has already begun: a sync writes to the database, which pokes this again, and must
 * not cancel itself that way.
 */
class Debouncer(private val scope: CoroutineScope, private val delayMs: Long, private val action: suspend () -> Unit) {
    private var waiting: Job? = null

    @Synchronized
    fun poke() {
        waiting?.cancel()
        waiting = scope.launch {
            delay(delayMs)
            scope.launch { action() }
        }
    }

    @Synchronized
    fun cancel() {
        waiting?.cancel()
        waiting = null
    }
}
