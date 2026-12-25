package io.github.zell71.shieldiptv.domain

/**
 * What to do when a live channel stops by itself. Most stops are short: the provider restarts the stream,
 * or the network drops for a moment. A few, such as a refused login, won't get better by asking again.
 */
object RetryPolicy {
    /** After this long playing without a stop, the next one starts counting from the beginning. */
    const val STEADY_MS = 30_000L

    private val waits = listOf(1_000L, 2_000L, 4_000L, 8_000L, 8_000L)
    private val finalStatuses = setOf(401, 403, 404)

    /** Media3 numbers its decoder and sound output errors 4001 to 5999: this TV can't play this version. */
    private val cannotPlay = 4_000..5_999

    /**
     * How long to wait before trying again, or null to give up. [attempt] counts from 0. [errorCode] is
     * Media3's, or null when the stream simply ended. [httpStatus] is the server's answer, when it gave one.
     */
    fun waitMs(attempt: Int, errorCode: Int?, httpStatus: Int?): Long? = when {
        httpStatus in finalStatuses -> null
        errorCode != null && errorCode in cannotPlay -> null
        else -> waits.getOrNull(attempt)
    }
}
