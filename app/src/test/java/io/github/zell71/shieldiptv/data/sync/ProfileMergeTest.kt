package io.github.zell71.shieldiptv.data.sync

import io.github.zell71.shieldiptv.data.secure.SourceSecrets
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileMergeTest {
    private val sydney = SyncedSource("s1", "Sydney", "m3u", secrets = SourceSecrets(playlistUrl = "https://example.invalid/a.m3u"))
    private val xtream = SyncedSource("s2", "Provider", "xtream", secrets = SourceSecrets(serverUrl = "http://example.invalid", username = "u", password = "p"))

    private fun favs(vararg keys: String) = SectionCodec.favourites(keys.mapIndexed { i, k -> SyncedFavourite("s1", k, k, i.toLong()) })
    private fun ui(pinned: List<String>) = SectionCodec.ui(SyncedUi(pinnedCountries = pinned))

    private fun profile(at: Long, vararg parts: Pair<String, JsonElement>) =
        Profile(savedAt = at, sections = parts.associate { it.first to Section(at, it.second) })

    private fun base(vararg parts: Pair<String, JsonElement>) = parts.associate { it.first to SectionCodec.hash(it.second) }

    @Test fun firstTvUploadsEverything() {
        val local = mapOf(Sections.FAVOURITES to favs("bbc one"))
        val r = ProfileMerge.merge(local, emptyMap(), emptyMap(), remote = null, now = 10)
        assertNotNull(r.upload)
        assertTrue(r.applyLocally.isEmpty())
        assertEquals(local[Sections.FAVOURITES], r.upload!!.sections[Sections.FAVOURITES]!!.data)
    }

    @Test fun newTvTakesTheSavedProfile() {
        val local = mapOf(Sections.SOURCES to SectionCodec.sources(emptyList()), Sections.UI to ui(listOf("UK")))
        val remote = profile(5, Sections.SOURCES to SectionCodec.sources(listOf(sydney)), Sections.UI to ui(listOf("AU")))
        val r = ProfileMerge.merge(local, emptyMap(), emptyMap(), remote, now = 10)
        assertEquals(remote.sections[Sections.SOURCES]!!.data, r.applyLocally[Sections.SOURCES])
        assertEquals(remote.sections[Sections.UI]!!.data, r.applyLocally[Sections.UI])
        assertNull("nothing new to upload", r.upload)
    }

    @Test fun onlyThisTvChanged() {
        val old = favs("bbc one")
        val new = favs("bbc one", "itv")
        val r = ProfileMerge.merge(mapOf(Sections.FAVOURITES to new), mapOf(Sections.FAVOURITES to 20L),
            base(Sections.FAVOURITES to old), profile(5, Sections.FAVOURITES to old), now = 30)
        assertTrue(r.applyLocally.isEmpty())
        assertEquals(new, r.upload!!.sections[Sections.FAVOURITES]!!.data)
        assertEquals(20L, r.upload!!.sections[Sections.FAVOURITES]!!.modifiedAt)
    }

    @Test fun onlyTheOtherTvChanged() {
        val old = favs("bbc one")
        val new = favs("bbc one", "sky news")
        val r = ProfileMerge.merge(mapOf(Sections.FAVOURITES to old), emptyMap(),
            base(Sections.FAVOURITES to old), profile(25, Sections.FAVOURITES to new), now = 30)
        assertEquals(new, r.applyLocally[Sections.FAVOURITES])
        assertNull(r.upload)
    }

    @Test fun bothChangedNewerWins() {
        val old = ui(listOf("UK"))
        val mine = ui(listOf("UK", "US"))
        val theirs = ui(listOf("AU"))
        val iWin = ProfileMerge.merge(mapOf(Sections.UI to mine), mapOf(Sections.UI to 40L),
            base(Sections.UI to old), profile(30, Sections.UI to theirs), now = 50)
        assertEquals(mine, iWin.upload!!.sections[Sections.UI]!!.data)
        val theyWin = ProfileMerge.merge(mapOf(Sections.UI to mine), mapOf(Sections.UI to 20L),
            base(Sections.UI to old), profile(30, Sections.UI to theirs), now = 50)
        assertEquals(theirs, theyWin.applyLocally[Sections.UI])
    }

    @Test fun firstSyncCombinesPlaylistsAndDropsTheSameLoginTwice() {
        val sameAsXtreamOnOtherTv = xtream.copy(syncId = "other-id", name = "My provider")
        val r = ProfileMerge.merge(
            mapOf(Sections.SOURCES to SectionCodec.sources(listOf(sydney, sameAsXtreamOnOtherTv))),
            mapOf(Sections.SOURCES to 5L), emptyMap(),
            profile(4, Sections.SOURCES to SectionCodec.sources(listOf(xtream))), now = 10,
        )
        val merged = SectionCodec.decodeList(SyncedSource.serializer(), r.upload!!.sections[Sections.SOURCES]!!.data)!!
        assertEquals(setOf("s1", "s2"), merged.map { it.syncId }.toSet())
        assertEquals(r.upload!!.sections[Sections.SOURCES]!!.data, r.applyLocally[Sections.SOURCES])
    }

    @Test fun historyIsCombinedNotReplaced() {
        val mine = SectionCodec.history(SyncedHistory(watch = listOf(SyncedWatch("s1", "bbc one", "BBC One", 100, 200)),
            progress = listOf(SyncedProgress("s2", "movie", "9", "Film", extension = "mkv", positionMs = 10, durationMs = 100, updatedAt = 50))))
        val theirs = SectionCodec.history(SyncedHistory(watch = listOf(SyncedWatch("s1", "itv", "ITV", 300, 400)),
            progress = listOf(SyncedProgress("s2", "movie", "9", "Film", extension = "mkv", positionMs = 70, durationMs = 100, updatedAt = 60))))
        val r = ProfileMerge.merge(mapOf(Sections.HISTORY to mine), emptyMap(), base(Sections.HISTORY to mine),
            profile(5, Sections.HISTORY to theirs), now = 10)
        val h = SectionCodec.decode(SyncedHistory.serializer(), r.upload!!.sections[Sections.HISTORY]!!.data)!!
        assertEquals(2, h.watch.size)
        assertEquals("newest place in the film wins", 70L, h.progress.single().positionMs)
        assertNotNull(r.applyLocally[Sections.HISTORY])
    }

    @Test fun unchangedSyncsNothing() {
        val f = favs("bbc one")
        val r = ProfileMerge.merge(mapOf(Sections.FAVOURITES to f), emptyMap(), base(Sections.FAVOURITES to f),
            profile(5, Sections.FAVOURITES to f), now = 10)
        assertNull(r.upload)
        assertTrue(r.applyLocally.isEmpty())
    }

    @Test fun partsFromANewerAppAreKept() {
        val f = favs("bbc one")
        val remote = Profile(savedAt = 5, sections = mapOf(
            Sections.FAVOURITES to Section(5, f),
            "recordings" to Section(5, SectionCodec.keys(SyncedKeys())),
        ))
        val r = ProfileMerge.merge(mapOf(Sections.FAVOURITES to favs("bbc one", "itv")), mapOf(Sections.FAVOURITES to 9L),
            base(Sections.FAVOURITES to f), remote, now = 10)
        assertNotNull(r.upload!!.sections["recordings"])
    }

    // ---- A new or wiped TV must never empty the others ----

    @Test fun aWipedTvWithNoBaseTakesTheSavedPlaylists() {
        val r = ProfileMerge.merge(mapOf(Sections.SOURCES to SectionCodec.sources(emptyList())), mapOf(Sections.SOURCES to 99L), emptyMap(),
            profile(5, Sections.SOURCES to SectionCodec.sources(listOf(sydney, xtream))), now = 100)
        assertEquals(2, SectionCodec.decodeList(SyncedSource.serializer(), r.applyLocally[Sections.SOURCES])!!.size)
        assertNull("uploads nothing empty", r.upload)
    }

    @Test fun removingTheLastPlaylistOnPurposeStillSyncs() {
        val both = SectionCodec.sources(listOf(sydney))
        val r = ProfileMerge.merge(mapOf(Sections.SOURCES to SectionCodec.sources(emptyList())), mapOf(Sections.SOURCES to 99L),
            base(Sections.SOURCES to both), profile(5, Sections.SOURCES to both), now = 100)
        assertEquals(SectionCodec.sources(emptyList()), r.upload!!.sections[Sections.SOURCES]!!.data)
    }

    @Test fun onAFirstSyncTheSavedMenuAndKeyWinHoweverNewThisTvIs() {
        val stamps = mapOf(Sections.UI to 1_000L, Sections.KEYS to 1_000L)
        val remote = profile(5, Sections.UI to ui(listOf("AU")), Sections.KEYS to SectionCodec.keys(SyncedKeys("saved-key")))
        val r = ProfileMerge.merge(mapOf(Sections.UI to ui(listOf("US")), Sections.KEYS to SectionCodec.keys(SyncedKeys())), stamps, emptyMap(), remote, now = 2_000)
        assertEquals(remote.sections.mapValues { it.value.data }, r.applyLocally)
        assertNull(r.upload)
    }

    @Test fun onAFirstSyncAKeyThatWasNeverSavedElsewhereIsKept() {
        val mine = SectionCodec.keys(SyncedKeys("my-key"))
        val r = ProfileMerge.merge(mapOf(Sections.KEYS to mine), mapOf(Sections.KEYS to 9L), emptyMap(),
            profile(5, Sections.KEYS to SectionCodec.keys(SyncedKeys())), now = 10)
        assertTrue(r.applyLocally.isEmpty())
        assertEquals(mine, r.upload!!.sections[Sections.KEYS]!!.data)
    }

    // ---- Unreadable is not empty ----

    @Test fun aListThatCannotBeReadIsNotAnEmptyOne() {
        val serializer = SyncedFavourite.serializer()
        assertEquals(1, SectionCodec.decodeList(serializer, favs("bbc one"))!!.size)
        assertEquals(emptyList<SyncedFavourite>(), SectionCodec.decodeList(serializer, SectionCodec.favourites(emptyList())))
        assertNull(SectionCodec.decodeList(serializer, ui(listOf("UK"))))
        assertNull(SectionCodec.decodeList(serializer, kotlinx.serialization.json.JsonPrimitive("nonsense")))
    }

    @Test fun mergingWithAnUnreadableListStopsTheSync() {
        val result = runCatching {
            ProfileMerge.merge(mapOf(Sections.SOURCES to SectionCodec.sources(listOf(sydney))), emptyMap(), emptyMap(),
                profile(5, Sections.SOURCES to SectionCodec.ui(SyncedUi())), now = 10)
        }
        assertTrue(result.exceptionOrNull() is BadProfileException)
    }

    // ---- Clocks ----

    @Test fun aCopyFromATvWithAClockAheadDoesNotStayNewest() {
        val day = 24 * 60 * 60 * 1000L
        val copies = mutableListOf<StoredProfile>()
        fun save(clock: Long) = ProfileNames.nextTime(clock, copies).also { copies += StoredProfile("id$it", ProfileNames.forTime(it), it) }
        val wrong = save(1_000 + day)
        val right = save(1_000)
        assertTrue(right > wrong)
        assertEquals(right, copies.maxBy { it.savedAt }.savedAt)
        assertEquals(listOf(wrong), ProfileNames.toDelete(copies, 1).map { it.savedAt })
    }

    @Test fun hashIgnoresOrderOfSets() {
        assertEquals(
            SectionCodec.hash(SectionCodec.ui(SyncedUi(expandedGroups = listOf("b", "a")))),
            SectionCodec.hash(SectionCodec.ui(SyncedUi(expandedGroups = listOf("a", "b")))),
        )
    }

    @Test fun keepsOnlyTheNewestFiveCopies() {
        val all = (1L..7L).map { StoredProfile("id$it", ProfileNames.forTime(it), it) }
        assertEquals(listOf(2L, 1L), ProfileNames.toDelete(all, 5).map { it.savedAt })
        assertEquals(1234L, ProfileNames.timeOf(ProfileNames.forTime(1234L)))
        assertNull(ProfileNames.timeOf("something-else.txt"))
    }
}
