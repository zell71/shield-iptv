package io.github.zell71.shieldiptv.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateParserTest {
    private val releases = """
        [
          {"tag_name": "test-3", "name": "", "draft": true, "prerelease": true, "assets": []},
          {"tag_name": "test-2", "name": "Test build", "draft": false, "prerelease": true, "assets": [
            {"name": "shield-iptv-test.apk", "size": 4200, "browser_download_url": "https://github.com/o/r/releases/download/test-2/shield-iptv-test.apk"},
            {"name": "version.json", "size": 80, "browser_download_url": "https://github.com/o/r/releases/download/test-2/version.json"}
          ]},
          {"tag_name": "test-1", "draft": false, "prerelease": true, "assets": [
            {"name": "shield-iptv-test.apk", "browser_download_url": "https://github.com/o/r/releases/download/test-1/shield-iptv-test.apk"}
          ]},
          {"tag_name": "elsewhere", "draft": false, "assets": [
            {"name": "a.apk", "browser_download_url": "https://example.invalid/a.apk"},
            {"name": "version.json", "browser_download_url": "https://example.invalid/version.json"}
          ]}
        ]
    """.trimIndent()

    @Test fun keepsOnlyFinishedReleasesWithBothFilesFromGitHub() {
        val list = UpdateParser.parseReleases(releases, "o/r")
        assertEquals(listOf("test-2"), list.map { it.tag })
        assertEquals(4200L, list.single().apkSize)
        assertTrue(list.single().prerelease)
    }

    @Test fun readsTheVersionFile() {
        val sha = "a".repeat(64)
        val v = UpdateParser.parseVersion("""{"versionCode": 140, "versionName": "0.9.40", "sha256": "$sha"}""")!!
        assertEquals(140, v.versionCode)
        assertEquals("0.9.40", v.versionName)
        assertEquals(sha, v.sha256)
    }

    @Test fun refusesAVersionFileWithoutAProperChecksum() {
        assertNull(UpdateParser.parseVersion("""{"versionCode": 140, "sha256": "abc"}"""))
        assertNull(UpdateParser.parseVersion("not json"))
    }

    @Test fun filesFromAnotherProjectAreRefused() {
        assertEquals(emptyList<String>(), UpdateParser.parseReleases(releases, "someone/else").map { it.tag })
        assertTrue(UpdateParser.isGitHubDownload("https://github.com/o/r/releases/download/v1/a.apk", "o/r"))
        listOf(
            "http://github.com/o/r/releases/download/v1/a.apk",
            "https://github.com/o/r2/releases/download/v1/a.apk",
            "https://github.com/o/r/releases/download/../../../../x/y/a.apk",
            "https://github.com.example.invalid/o/r/releases/download/v1/a.apk",
        ).forEach { assertEquals(it, false, UpdateParser.isGitHubDownload(it, "o/r")) }
    }

    private fun build(code: Int, test: Boolean) =
        ReleaseInfo("t$code", "t$code", test, "apk", 0, "json") to VersionInfo(code, "0.9.$code", "a".repeat(64))

    @Test fun testBuildsAreOfferedOnlyWhenAskedFor() {
        val mixed = listOf(build(120, false), build(150, true), build(110, true), build(130, false), build(90, false))
        assertEquals(130, UpdateParser.pick(mixed, 100, includeTests = false)?.second?.versionCode)
        assertEquals(150, UpdateParser.pick(mixed, 100, includeTests = true)?.second?.versionCode)
        assertEquals(150, UpdateParser.pick(mixed.reversed(), 100, includeTests = true)?.second?.versionCode)
        assertNull(UpdateParser.pick(mixed, 130, includeTests = false))
        assertNull(UpdateParser.pick(mixed, 150, includeTests = true))
        assertNull(UpdateParser.pick(emptyList(), 1, includeTests = true))
    }

    @Test fun looksOnceADayAndAnHourAfterAFailure() {
        val hour = 60 * 60 * 1000L
        val now = 1_798_013_400_000L
        assertTrue("never looked", UpdateSchedule.isDue(0, 0, now))
        assertEquals("looked today", false, UpdateSchedule.isDue(now - 3 * hour, 0, now))
        assertTrue("looked yesterday", UpdateSchedule.isDue(now - 24 * hour, 0, now))
        assertEquals("failed just now", false, UpdateSchedule.isDue(now - 30 * hour, now - hour / 2, now))
        assertTrue("failed an hour ago", UpdateSchedule.isDue(now - 30 * hour, now - hour, now))
        assertTrue("the clock was wrong", UpdateSchedule.isDue(now + 99 * hour, 0, now))
    }
}
