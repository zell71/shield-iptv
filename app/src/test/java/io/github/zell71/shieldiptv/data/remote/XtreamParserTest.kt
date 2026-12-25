package io.github.zell71.shieldiptv.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Made-up replies in the Xtream Codes shape. No real provider is contacted in tests.
class XtreamParserTest {
    @Test fun activeAccount() {
        val body = """{"user_info":{"auth":1,"status":"Active","exp_date":"1767225600","max_connections":"2","active_cons":0},"server_info":{"timezone":"Europe/London"}}"""
        val account = XtreamParser.parseAccount(body)
        assertEquals("Active", account.status)
        assertEquals(2, account.maxConnections)
        assertEquals(1767225600L, account.expiresAt)
    }

    @Test(expected = SourceException::class)
    fun rejectedLogin() {
        XtreamParser.parseAccount("""{"user_info":{"auth":0}}""")
    }

    @Test(expected = SourceException::class)
    fun rejectedLoginAsText() {
        XtreamParser.parseAccount("""{"user_info":{"auth":"0","status":"Active"}}""")
    }

    private fun refusal(status: String?, expires: String = "null"): String? {
        val field = if (status == null) "" else ""","status":"$status""""
        return XtreamParser.refusal(XtreamParser.parseAccount("""{"user_info":{"auth":1$field,"exp_date":$expires}}"""), java.time.ZoneOffset.UTC)
    }

    @Test fun onlyClearRefusalsStopARefresh() {
        listOf("Active", "active", "Trial", "", null, "Something new").forEach { assertNull(it, refusal(it)) }
        assertEquals("The provider says this account is banned", refusal("Banned"))
        assertEquals("The provider says this account is disabled", refusal("DISABLED"))
    }

    @Test fun anExpiredAccountSaysWhen() {
        assertEquals("The provider says this account expired on 1 Jan 2026", refusal("Expired", "\"1767225600\""))
        assertEquals("The provider says this account has expired", refusal("Expired"))
    }

    @Test fun categories() {
        val body = """[{"category_id":"1","category_name":"UK| GENERAL ᴴᴰ","parent_id":0},{"category_id":2,"category_name":"US| NEWS"}]"""
        val cats = XtreamParser.parseCategories(body)
        assertEquals(listOf("1", "2"), cats.map { it.id })
        assertEquals("US| NEWS", cats[1].name)
    }

    @Test fun streamsWithMixedTypes() {
        val body = """[
            {"num":1,"name":"UK: SAMPLE ONE HD","stream_type":"live","stream_id":101,"stream_icon":"","epg_channel_id":"sample.one","category_id":"1","tv_archive":0},
            {"num":"2","name":"UK: SAMPLE TWO","stream_id":"102","stream_icon":"http://example.invalid/2.png","epg_channel_id":null,"category_id":"1","tv_archive":1}
        ]"""
        val streams = XtreamParser.parseStreams(body)
        assertEquals(listOf("101", "102"), streams.map { it.streamId })
        assertNull(streams[0].logoUrl)
        assertNull(streams[1].epgChannelId)
        assertEquals(2, streams[1].num)
        assertEquals(true, streams[1].hasArchive)
    }

    @Test fun emptyObjectMeansNoStreams() {
        assertEquals(0, XtreamParser.parseStreams("{}").size)
    }

    @Test fun liveUrlShape() {
        val login = XtreamLogin("example.invalid:8080/", "user", "pass")
        assertEquals("http://example.invalid:8080/live/user/pass/101.ts", XtreamUrls.live(login, "101", "ts"))
    }
}
