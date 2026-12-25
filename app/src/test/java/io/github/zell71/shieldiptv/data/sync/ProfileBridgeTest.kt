package io.github.zell71.shieldiptv.data.sync

import android.content.Context
import androidx.room.Room
import io.github.zell71.shieldiptv.backgroundScope
import io.github.zell71.shieldiptv.data.RepositoryTestBase
import io.github.zell71.shieldiptv.data.db.AppDatabase
import io.github.zell71.shieldiptv.data.db.FavouriteEntity
import io.github.zell71.shieldiptv.data.prefs.UiPrefs
import io.github.zell71.shieldiptv.data.secure.SourceSecrets
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileBridgeTest : RepositoryTestBase() {
    private val bridge by lazy { ProfileBridge(db, vault, repo, media, UiPrefs(context)) }
    private val remote = SyncedSource("from-elsewhere", "Bedroom list", "m3u", secrets = SourceSecrets(playlistUrl = "https://example.invalid/b.m3u"))

    @Test fun aNewDatabaseForgetsTheLastSync() {
        val prefs = context.getSharedPreferences(SyncMarks.PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString("base_sources", "x").putString("seen_ui", "y").putLong("stamp_keys", 5).putBoolean("sync_on", true).commit()
        val fresh = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries()
            .addCallback(SyncMarks.ClearOnNewDatabase(context)).build()
        runBlocking { fresh.sources().getAll() }
        fresh.close()
        assertEquals(setOf("sync_on"), prefs.all.keys)
    }

    @Test fun aLoginThatCannotBeReadStopsTheSync() {
        val id = addPlaylist(Ch("UK: SAMPLE ONE"))
        vault.unreadable += id
        assertTrue(runCatching { runBlocking { bridge.snapshot(now) } }.exceptionOrNull() is UnreadableLoginException)
    }

    @Test fun partsFromAnotherTvAreAppliedTogether() = runBlocking {
        val here = addPlaylist(Ch("UK: SAMPLE ONE"))
        val refresh = bridge.apply(mapOf(
            Sections.SOURCES to SectionCodec.sources(listOf(remote)),
            Sections.FAVOURITES to SectionCodec.favourites(listOf(SyncedFavourite("from-elsewhere", "UK|bbc one", "BBC One", 1))),
        ))
        val source = db.sources().getAll().single()
        assertEquals("Bedroom list", source.name)
        assertEquals(listOf(source.id), refresh)
        assertEquals(remote.secrets, vault.get(source.id))
        assertEquals(1, db.sync().favourites().size)
        assertEquals("the one that isn't in the profile is gone, login and all", setOf(source.id), vault.ids)
        assertEquals(emptyMap<String, Int>(), rowsLeft(here).filterValues { it > 0 })
    }

    @Test fun aPartThatCannotBeReadChangesNothing() = runBlocking {
        val here = addPlaylist(Ch("UK: SAMPLE ONE"))
        db.guide().addFavourite(FavouriteEntity(here, "UK|sample one", "SAMPLE ONE", 1))
        val result = runCatching {
            bridge.apply(mapOf(Sections.SOURCES to SectionCodec.sources(listOf(remote)), Sections.FAVOURITES to SectionCodec.ui(SyncedUi())))
        }
        assertTrue(result.exceptionOrNull() is BadProfileException)
        assertEquals(listOf("My list"), db.sources().getAll().map { it.name })
        assertEquals(1, db.sync().favourites().size)
        assertEquals(setOf(here), vault.ids)
    }

    /** One background job failing must not stop the others, or close the app. */
    @Test fun aFailedJobLeavesTheRestRunning() = runBlocking {
        val scope = backgroundScope()
        scope.launch { error("made-up trouble") }.join()
        val after = CompletableDeferred<Boolean>()
        scope.launch { after.complete(true) }
        assertTrue(withTimeout(5_000) { after.await() })
    }
}
