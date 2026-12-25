package io.github.zell71.shieldiptv.data

import io.github.zell71.shieldiptv.data.db.ChannelEntity
import io.github.zell71.shieldiptv.data.db.KIND_MOVIE
import io.github.zell71.shieldiptv.data.db.ProgressEntity
import io.github.zell71.shieldiptv.data.guide.GuideProgramme
import io.github.zell71.shieldiptv.data.remote.DuplicateSourceException
import io.github.zell71.shieldiptv.domain.ChannelMerging
import io.github.zell71.shieldiptv.domain.MergedChannel
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceRepositoryTest : RepositoryTestBase() {
    private fun channels(id: Long): List<ChannelEntity> = runBlocking { db.channels().allChannels(id) }
    private fun merged(id: Long): List<MergedChannel> = ChannelMerging.merge(channels(id).map { it.toInfo() })
    private fun source(id: Long) = runBlocking { db.sources().get(id) }!!

    // ---- Saving and refreshing ----

    @Test fun aRefreshSavesCategoriesAndChannels() {
        val id = addPlaylist(Ch("UK: SAMPLE ONE HD"), Ch("UK: SAMPLE ONE HEVC"), Ch("UK: SAMPLE NEWS", "UK| NEWS"))
        assertEquals(listOf("UK| GENERAL", "UK| NEWS"), runBlocking { db.channels().observeCategories(id).first() }.map { it.rawName })
        assertEquals(3, channels(id).size)
        assertEquals(listOf("SAMPLE ONE", "SAMPLE NEWS"), merged(id).map { it.name })
        assertEquals(3, source(id).channelCount)
        assertNull(source(id).lastError)
    }

    @Test fun streamAddressesAreSavedEncrypted() {
        val id = addPlaylist(Ch("UK: SAMPLE ONE"))
        val saved = channels(id).single()
        assertFalse(saved.directUrl!!.contains("example.invalid"))
        assertEquals("http://example.invalid/${"UK: SAMPLE ONE".hashCode()}.ts",
            runBlocking { repo.streamUrl(id, merged(id).single().variants.single()) })
    }

    @Test fun aFavouriteIsStillThereAfterARefresh() = runBlocking {
        val id = addPlaylist(Ch("UK: SAMPLE ONE"), Ch("UK: SAMPLE TWO"))
        repo.toggleFavourite(id, merged(id).first(), isFavourite = false)
        answer("list.m3u", playlist(Ch("UK: SAMPLE TWO"), Ch("UK: SAMPLE ONE FHD")))
        repo.refresh(id)
        assertEquals(listOf("SAMPLE ONE"), repo.favouriteChannels(id).first().map { it.name })
    }

    @Test fun favouritesWithAccentsAndOtherAlphabetsAreFound() = runBlocking {
        val id = addPlaylist(Ch("FR: ÉTOILE", "FR| GENERAL"), Ch("RU: РОССИЯ 24", "RU| NEWS"))
        merged(id).forEach { repo.toggleFavourite(id, it, isFavourite = false) }
        assertEquals(setOf("ÉTOILE", "РОССИЯ 24"), repo.favouriteChannels(id).first().map { it.name }.toSet())
        merged(id).forEach { assertEquals(1, repo.versionsOf(id, it).size) }
    }

    @Test fun theSameNameInTwoCountriesIsTwoChannels() = runBlocking {
        val id = addPlaylist(Ch("UK: MTV", "UK| MUSIC"), Ch("US: MTV", "US| MUSIC"), Ch("MTV HD", "UK| MUSIC HD"))
        val uk = merged(id).single { it.countryCode == "UK" }
        repo.toggleFavourite(id, uk, isFavourite = false)
        assertEquals(listOf("UK"), repo.favouriteChannels(id).first().map { it.countryCode })
        assertEquals("the one with no country takes its category's", setOf("UK: MTV", "MTV HD"), repo.versionsOf(id, uk).map { it.channelName }.toSet())
    }

    @Test fun mergingGivesTheSameResultInTheBackground() = runBlocking {
        val id = addPlaylist(Ch("UK: SAMPLE ONE HD"), Ch("UK: SAMPLE ONE"), Ch("UK: SAMPLE TWO"))
        assertEquals(merged(id), repo.mergedChannels(id, listOf("UK| GENERAL")).first())
    }

    @Test fun aBadReplyKeepsTheSavedChannels() = runBlocking {
        val id = addPlaylist(Ch("UK: SAMPLE ONE"), Ch("UK: SAMPLE TWO"))
        listOf("[]", "{}", "", "#EXTM3U\n", "<html><body>Please sign in</body></html>").forEach { body ->
            answer("list.m3u", body)
            repo.refresh(id)
            assertEquals(body, 2, channels(id).size)
            assertNotNull(body, source(id).lastError)
        }
        answer("list.m3u", playlist(Ch("UK: SAMPLE ONE")))
        repo.refresh(id)
        assertEquals(1, channels(id).size)
        assertNull(source(id).lastError)
    }

    @Test fun anEmptyXtreamReplyKeepsTheSavedChannels() = runBlocking {
        xtreamAnswers()
        val id = addXtream()
        repo.refresh(id)
        assertEquals(1, channels(id).size)
        listOf("[]", "{}").forEach { body ->
            answer("get_live_streams", body)
            repo.refresh(id)
            assertEquals(body, 1, channels(id).size)
            assertNotNull(body, source(id).lastError)
        }
    }

    // ---- Movies and series ----

    @Test fun anEmptyReplyKeepsTheSavedMovies() = runBlocking {
        xtreamAnswers()
        val id = addXtream()
        media.refresh(id, force = true)
        assertEquals("Sample Film", db.media().movie(id, "501")?.title)
        assertEquals(1, source(id).seriesCount)
        answer("get_vod_streams", "[]")
        media.refresh(id, force = true)
        assertNotNull(db.media().movie(id, "501"))
        assertNotNull(source(id).mediaError)
    }

    // ---- Removing ----

    @Test fun removingAPlaylistLeavesNothingOfIt() = runBlocking {
        val id = addPlaylist(Ch("UK: SAMPLE ONE", id = "one"))
        answer("guide.xml", guide(Show("one", "News", now)))
        repo.refreshGuide(id, force = true)
        val channel = merged(id).single()
        repo.toggleFavourite(id, channel, isFavourite = false)
        repo.createGroup(id, "Mine", channel)
        repo.toggleReminder(id, channel, GuideProgramme("one", now + hour, now + 2 * hour, "Later", null, null))
        repo.logWatch(id, channel, now - hour, now)
        repo.setHidden(id, "UK|general", true)
        db.media().saveProgress(ProgressEntity(id, KIND_MOVIE, "9", "Film", null, null, null, null, "mkv", 60_000, 100_000, now))
        assertTrue("every kind of row is there first", listOf("sources", "channels", "favourites", "progress", "programmes").all { rowsLeft(id)[it]!! > 0 })
        assertEquals(setOf(id), vault.ids)

        repo.remove(id)
        assertEquals(emptyMap<String, Int>(), rowsLeft(id).filterValues { it > 0 })
        assertEquals("the login goes too", emptySet<Long>(), vault.ids)
    }

    @Test fun removingDuringARefreshBringsNothingBack() = runBlocking {
        val id = addPlaylist(Ch("UK: SAMPLE ONE"))
        val started = CountDownLatch(1)
        answer("list.m3u") {
            started.countDown()
            MockResponse().setBody(playlist(Ch("UK: SAMPLE ONE"), Ch("UK: SAMPLE TWO"))).setBodyDelay(700, TimeUnit.MILLISECONDS)
        }
        val refresh = launch(Dispatchers.IO) { repo.refresh(id) }
        launch(Dispatchers.IO) { started.await(5, TimeUnit.SECONDS); repo.remove(id) }.join()
        refresh.join()
        assertEquals(emptyMap<String, Int>(), rowsLeft(id).filterValues { it > 0 })
    }

    @Test fun playlistAndGuideRefreshesDontUndoEachOther() = runBlocking {
        val id = addPlaylist(Ch("UK: SAMPLE ONE", id = "one"))
        answer("list.m3u") { MockResponse().setBody(playlist(Ch("UK: SAMPLE ONE", id = "one"), Ch("UK: SAMPLE TWO"))).setBodyDelay(300, TimeUnit.MILLISECONDS) }
        answer("guide.xml", guide(Show("one", "News", now)))
        listOf(async(Dispatchers.IO) { repo.refresh(id) }, async(Dispatchers.IO) { repo.refreshGuide(id, force = true) }).awaitAll()
        val saved = source(id)
        assertEquals(2, saved.channelCount)
        assertNotNull(saved.guideCheckedAt)
        assertNotNull(saved.guideCoversUntil)
        assertNull(saved.lastError)
        assertNull(saved.guideError)
    }

    // ---- The same playlist twice ----

    @Test fun theSamePlaylistCannotBeAddedTwice() = runBlocking {
        answer("list.m3u", playlist(Ch("UK: SAMPLE ONE")))
        repo.addM3u("Sydney", address("list.m3u"), null)
        val again = runCatching { repo.addM3u("Another name", " " + address("list.m3u") + " ", address("guide.xml")) }.exceptionOrNull()
        assertTrue(again is DuplicateSourceException)
        assertTrue(again!!.message!!.contains("\"Sydney\""))
        assertEquals(1, db.sources().getAll().size)
        assertEquals("nothing left behind", 1, vault.ids.size)
    }

    @Test fun pressingAddTwiceQuicklyAddsItOnce() = runBlocking {
        val results = List(4) { async(Dispatchers.IO) { runCatching { repo.addM3u("Sydney", address("list.m3u"), null) } } }.awaitAll()
        assertEquals(1, results.count { it.isSuccess })
        assertEquals(1, db.sources().getAll().size)
    }

    @Test fun theSameXtreamLoginCannotBeAddedTwice() = runBlocking {
        addXtream(user = "someone")
        assertTrue(runCatching { addXtream(user = "someone", password = "changed") }.exceptionOrNull() is DuplicateSourceException)
        addXtream(user = "someone else")
        assertEquals("a taken name gets a number", listOf("Provider", "Provider 2"), db.sources().getAll().map { it.name })
    }

    // ---- Changing a login ----

    @Test fun aNewPasswordKeepsEverythingElse() = runBlocking {
        xtreamAnswers()
        val id = addXtream()
        repo.refresh(id)
        repo.toggleFavourite(id, merged(id).single(), isFavourite = false)
        val syncId = source(id).syncId
        repo.updateXtream(id, "New name", address(""), "someone", "new-password")
        repo.refresh(id)
        assertEquals("new-password", vault.get(id)!!.password)
        assertEquals("New name", source(id).name)
        assertEquals(syncId, source(id).syncId)
        assertEquals(1, repo.favouriteChannels(id).first().size)
        repo.updateXtream(id, "New name", address(""), "someone", "")
        assertEquals("blank keeps the saved one", "new-password", vault.get(id)!!.password)
    }

    @Test fun editingShowsNoPasswordAndNoFullAddress() = runBlocking {
        val id = repo.addM3u("List", "https://example.invalid/list.m3u?token=hunter2", null)
        val shown = repo.editable(id)!!
        assertEquals("example.invalid", shown.playlistHost)
        assertFalse(shown.toString().contains("hunter2"))
        repo.updateM3u(id, "Renamed", "", "")
        assertEquals("blank keeps the address", "https://example.invalid/list.m3u?token=hunter2", vault.get(id)!!.playlistUrl)
        assertEquals("Renamed", source(id).name)
    }

    @Test fun editingCannotMakeADuplicate() = runBlocking {
        repo.addM3u("One", address("one.m3u"), null)
        val two = repo.addM3u("Two", address("two.m3u"), null)
        assertTrue(runCatching { repo.updateM3u(two, "Two", address("one.m3u"), "") }.exceptionOrNull() is DuplicateSourceException)
        repo.updateM3u(two, "Two", address("two.m3u"), "")
    }

    // ---- The guide ----

    @Test fun pastShowsAreKeptWhereTheyCanBeReplayed() = runBlocking {
        val id = addPlaylist(Ch("UK: SAMPLE ONE", id = "one", days = 7), Ch("UK: SAMPLE TWO", id = "two"))
        answer("guide.xml", guide(
            Show("one", "one 6 days ago", now - 6 * day), Show("one", "one 9 days ago", now - 9 * day), Show("one", "one now", now),
            Show("two", "two 6 days ago", now - 6 * day), Show("two", "two yesterday", now - day), Show("two", "two now", now + 1),
        ))
        repo.refreshGuide(id, force = true)
        assertNull(source(id).guideError)
        assertEquals(listOf("one 6 days ago", "two yesterday", "one now", "two now"), titles(id))
        assertEquals("the guide goes back as far as the best channel", 7, repo.guideDaysBack(id).first())
    }

    @Test fun aShowThatMovesLeavesItsOldTime() = runBlocking {
        val id = addPlaylist(Ch("UK: SAMPLE ONE", id = "one"), Ch("UK: SAMPLE TWO", id = "two"))
        answer("guide.xml", guide(Show("one", "Film", now + 2 * hour), Show("one", "Earlier today", now - 3 * hour), Show("two", "Quiz", now + 2 * hour + 1)))
        repo.refreshGuide(id, force = true)
        // The film moves an hour, and the other channel is missing from this download.
        answer("guide.xml", guide(Show("one", "Film", now + 3 * hour)))
        repo.refreshGuide(id, force = true)
        assertEquals(listOf("Earlier today", "Quiz", "Film"), titles(id))
    }

    @Test fun aBrokenGuideChangesNothing() = runBlocking {
        val id = addPlaylist(Ch("UK: SAMPLE ONE", id = "one"))
        answer("guide.xml", guide(Show("one", "News", now + hour)))
        repo.refreshGuide(id, force = true)
        val cutShort = guide(*Array(1_200) { Show("one", "New $it", now + it * hour / 10, hour / 10) }).dropLast(200)
        listOf(cutShort, "", "<html></html>", guide(Show("elsewhere", "Not yours", now))).forEach { body ->
            answer("guide.xml", body)
            repo.refreshGuide(id, force = true)
            assertEquals(listOf("News"), titles(id))
            assertNotNull(source(id).guideError)
        }
        assertEquals("the download is deleted whatever happens", 0, guideFolder.listFiles().orEmpty().size)
    }

    @Test fun anUntidyGuideIsReadAnyway() = runBlocking {
        val id = addPlaylist(Ch("UK: SAMPLE ONE", id = "one"))
        val body = guide(Show("one", "Tom & Jerry&nbsp;Show", now + hour), Show("one", "Next", now + 2 * hour))
        answer("guide.xml", body)
        repo.refreshGuide(id, force = true)
        assertEquals(source(id).guideError, 2, titles(id).size)
        assertTrue(titles(id).first(), titles(id).first().startsWith("Tom & Jerry"))
    }

    @Test fun aNewChannelGetsItsGuide() = runBlocking {
        val shows = listOf("one", "two").flatMap { c -> (0 until 60).map { Show(c, "$c $it", now + it * hour) } }
        answer("guide.xml", guide(*shows.toTypedArray()))
        val id = addPlaylist(Ch("UK: SAMPLE ONE", id = "one"))
        repo.refreshGuide(id, force = false)
        assertTrue("only the channels you have are saved", titles(id).none { it.startsWith("two") })
        answer("list.m3u", playlist(Ch("UK: SAMPLE ONE", id = "one"), Ch("UK: SAMPLE TWO", id = "two")))
        repo.refresh(id)
        assertTrue(titles(id).any { it.startsWith("two") })
    }

    // ---- Logins stay out of files ----

    @Test fun nothingWithTheLoginIsLeftInTheCache() = runBlocking {
        xtreamAnswers()
        answer("xmltv.php", guide(Show("one", "News", now)))
        val id = addXtream(password = "hunter2")
        repo.refresh(id)
        repo.refreshGuide(id, force = true)
        media.refresh(id, force = true)
        val files = context.cacheDir.walkTopDown().filter { it.isFile }.toList()
        assertEquals(emptyList<String>(), files.filter { "hunter2" in it.readText(Charsets.ISO_8859_1) || "hunter2" in it.name }.map { it.name })
    }
}
