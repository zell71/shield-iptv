package io.github.zell71.shieldiptv.work

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import org.robolectric.RuntimeEnvironment
import io.github.zell71.shieldiptv.data.db.ReminderEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ReminderTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val start = 1_798_013_400_000L
    private val reminder = ReminderEntity(3, "UK|bbc one", start, start + 3_600_000, "BBC One", "Evening News")

    @Before fun allowNotifications() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    private fun shown(now: Long, stillSet: Boolean = true): List<String> {
        val asked = mutableListOf<Triple<Long, String, Long>>()
        runBlocking {
            ReminderNotifier(app) { source, key, at -> asked += Triple(source, key, at); stillSet }
                .show(ReminderScheduler.intentFor(app, reminder), now)
        }
        if (asked.isNotEmpty()) assertEquals(Triple(3L, "UK|bbc one", start), asked.single())
        return shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
            .map { "${it.extras.getString(Notification.EXTRA_TITLE)}: ${it.extras.getString(Notification.EXTRA_TEXT)}" }
    }

    @Test fun aReminderThatsStillSetIsShown() =
        assertEquals(listOf("Evening News: Starts in 2 minutes on BBC One"), shown(start - 110_000))

    @Test fun aRemovedReminderIsNot() = assertEquals(emptyList<String>(), shown(start - 110_000, stillSet = false))

    @Test fun aLateReminderSaysSoOrStaysQuiet() {
        assertEquals("Starts in 2 minutes", ReminderNotifier.timing(start, start - 120_000))
        assertEquals("Starts in a minute", ReminderNotifier.timing(start, start - 30_000))
        assertEquals("Has started", ReminderNotifier.timing(start, start + 4 * 60_000))
        assertNull(ReminderNotifier.timing(start, start + 6 * 60_000))
        assertEquals(emptyList<String>(), shown(start + 6 * 60_000))
    }

    @Test fun theQuestionIsAskedOnceAndOnlyIfNeeded() {
        val scheduler = ReminderScheduler(app)
        assertFalse("already allowed", scheduler.shouldAskToNotify())
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(scheduler.shouldAskToNotify())
        assertFalse(scheduler.shouldAskToNotify())
    }
}
