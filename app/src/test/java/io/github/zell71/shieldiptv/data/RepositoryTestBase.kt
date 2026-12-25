package io.github.zell71.shieldiptv.data

import android.content.Context
import androidx.room.Room
import org.robolectric.RuntimeEnvironment
import io.github.zell71.shieldiptv.data.db.AppDatabase
import io.github.zell71.shieldiptv.data.guide.GuideClient
import io.github.zell71.shieldiptv.data.media.ArtworkClient
import io.github.zell71.shieldiptv.data.media.MediaRepository
import io.github.zell71.shieldiptv.data.remote.M3uClient
import io.github.zell71.shieldiptv.data.remote.XtreamClient
import io.github.zell71.shieldiptv.data.secure.FieldCipher
import io.github.zell71.shieldiptv.data.secure.SecretVault
import io.github.zell71.shieldiptv.data.secure.SourceSecrets
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Logins kept in memory, because the Android Keystore isn't there in tests. */
class MemoryVault : SecretVault {
    private val logins = ConcurrentHashMap<Long, SourceSecrets>()
    private val texts = ConcurrentHashMap<String, String>()
    private var field: ByteArray? = null

    /** Playlists whose login is saved but can't be opened. */
    val unreadable = mutableSetOf<Long>()

    override fun put(sourceId: Long, secrets: SourceSecrets) { logins[sourceId] = secrets; unreadable -= sourceId }
    override fun get(sourceId: Long): SourceSecrets? = if (sourceId in unreadable) null else logins[sourceId]
    override fun remove(sourceId: Long) { logins.remove(sourceId) }
    override fun putText(key: String, value: String?) { if (value.isNullOrBlank()) texts.remove(key) else texts[key] = value }
    override fun getText(key: String): String? = texts[key]
    override fun fieldKey(): ByteArray = field ?: ByteArray(32) { (it * 7).toByte() }.also { field = it }
    override fun removeFieldKey() { field = null }

    val ids: Set<Long> get() = logins.keys.toSet()
}

/** A real database in memory and a small web server, with the app's own repositories between them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
abstract class RepositoryTestBase {
    protected val context: Context = RuntimeEnvironment.getApplication()
    protected val server = MockWebServer()
    protected val vault = MemoryVault()
    protected lateinit var db: AppDatabase
    protected lateinit var repo: SourceRepository
    protected lateinit var media: MediaRepository

    /** What the server answers, by the end of the path or by an Xtream action. */
    private val answers = ConcurrentHashMap<String, () -> MockResponse>()
    protected val asked = ConcurrentHashMap<String, Int>()

    @Before fun openEverything() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                val key = url.queryParameter("action") ?: url.pathSegments.last()
                asked.merge(key, 1, Int::plus)
                return answers[key]?.invoke() ?: MockResponse().setResponseCode(404)
            }
        }
        server.start()
        val http = OkHttpClient.Builder().readTimeout(10, TimeUnit.SECONDS).build()
        val xtream = XtreamClient(http)
        repo = SourceRepository(db, vault, xtream, M3uClient(http), GuideClient(http, guideFolder), FieldCipher { vault.fieldKey() })
        media = MediaRepository(db, repo, vault, xtream, ArtworkClient(http, server.url("/tmdb"), server.url("/tvmaze")), region = "US")
    }

    @After fun closeEverything() {
        db.close()
        server.shutdown()
    }

    protected val guideFolder get() = File(context.cacheDir, "guide")

    protected fun answer(key: String, body: String) { answers[key] = { MockResponse().setBody(body) } }
    protected fun answer(key: String, response: () -> MockResponse) { answers[key] = response }
    protected fun address(path: String) = server.url("/$path").toString()

    // ---- An M3U playlist ----

    /** Each channel is name, group, tvg-id, and how many days it keeps. */
    protected data class Ch(val name: String, val group: String = "UK| GENERAL", val id: String = "", val days: Int = 0)

    protected fun playlist(vararg channels: Ch) = buildString {
        appendLine("#EXTM3U")
        channels.forEach { c ->
            val catchup = if (c.days > 0) " catchup=\"default\" catchup-days=\"${c.days}\"" else ""
            appendLine("#EXTINF:-1 tvg-id=\"${c.id}\" group-title=\"${c.group}\"$catchup,${c.name}")
            appendLine("http://example.invalid/${c.name.hashCode()}.ts")
        }
    }

    protected fun addPlaylist(vararg channels: Ch): Long = runBlocking {
        answer("list.m3u", playlist(*channels))
        repo.addM3u("My list", address("list.m3u"), address("guide.xml")).also { repo.refresh(it) }
    }

    // ---- Its guide ----

    protected val now = System.currentTimeMillis()
    protected val hour = 60 * 60 * 1000L
    protected val day = 24 * hour

    protected data class Show(val channel: String, val title: String, val start: Long, val length: Long = 60 * 60 * 1000L)

    private val time = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC)
    private fun at(ms: Long) = time.format(Instant.ofEpochMilli(ms)) + " +0000"

    protected fun guide(vararg shows: Show, channels: List<String> = shows.map { it.channel }.distinct()) = buildString {
        append("<?xml version=\"1.0\"?><tv>")
        channels.forEach { append("<channel id=\"$it\"><display-name>$it</display-name></channel>") }
        shows.forEach { append("<programme channel=\"${it.channel}\" start=\"${at(it.start)}\" stop=\"${at(it.start + it.length)}\"><title>${it.title}</title></programme>") }
        append("</tv>")
    }

    protected fun titles(sourceId: Long): List<String> = query("SELECT title FROM programmes WHERE sourceId = $sourceId ORDER BY start") { it.getString(0) }

    protected fun <T> query(sql: String, read: (android.database.Cursor) -> T): List<T> =
        db.openHelper.readableDatabase.query(sql).use { c -> buildList { while (c.moveToNext()) add(read(c)) } }

    /** How many rows a playlist still has anywhere, by table. */
    protected fun rowsLeft(sourceId: Long): Map<String, Int> {
        val tables = query("SELECT name FROM sqlite_master WHERE type = 'table'") { it.getString(0) }
        return tables.mapNotNull { table ->
            val columns = query("PRAGMA table_info(`$table`)") { it.getString(1) }
            val column = when {
                table == "sources" -> "id"
                "sourceId" in columns -> "sourceId"
                else -> return@mapNotNull null
            }
            table to query("SELECT COUNT(*) FROM `$table` WHERE `$column` = $sourceId") { it.getInt(0) }.single()
        }.toMap()
    }

    // ---- An Xtream provider ----

    protected fun xtreamAnswers(streams: String = """[{"num":1,"name":"UK: SAMPLE ONE HD","stream_id":101,"category_id":"1"}]""") {
        answer("player_api.php", """{"user_info":{"auth":1,"status":"Active"},"server_info":{"timezone":"UTC"}}""")
        answer("get_live_categories", """[{"category_id":"1","category_name":"UK| GENERAL"}]""")
        answer("get_live_streams", streams)
        answer("get_vod_categories", """[{"category_id":"5","category_name":"EN - Action"}]""")
        answer("get_vod_streams", """[{"stream_id":501,"name":"EN - Sample Film (2020)","category_id":"5","container_extension":"mkv"}]""")
        answer("get_series_categories", """[{"category_id":"6","category_name":"EN - Drama"}]""")
        answer("get_series", """[{"series_id":601,"name":"EN - Sample Show","category_id":"6"}]""")
    }

    protected fun addXtream(name: String = "Provider", user: String = "someone", password: String = "hunter2"): Long =
        runBlocking { repo.addXtream(name, address(""), user, password) }
}
