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
        val list = UpdateParser.parseReleases(releases)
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
}
