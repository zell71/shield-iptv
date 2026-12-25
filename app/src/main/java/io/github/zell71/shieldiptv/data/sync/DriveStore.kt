package io.github.zell71.shieldiptv.data.sync

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** One saved copy of the encrypted profile. */
data class StoredProfile(val id: String, val name: String, val savedAt: Long)

/**
 * Where the encrypted profile is kept: always in the signed-in person's own cloud storage, never on a
 * server the app's maker runs. Only ever sees scrambled bytes. Google Drive's hidden app folder is the
 * one in use; another provider's app folder (such as OneDrive's) could stand in without changing anything else.
 */
interface ProfileStore {
    /** Saved copies, newest first. */
    suspend fun versions(): List<StoredProfile>
    suspend fun read(profile: StoredProfile): ByteArray
    /** Saves a new copy, then deletes all but the newest [keep]. */
    suspend fun save(bytes: ByteArray, now: Long, keep: Int = KEEP_VERSIONS): StoredProfile
    /** Deletes every saved copy, for "remove my profile from Google Drive". */
    suspend fun deleteAll()

    companion object {
        const val KEEP_VERSIONS = 5
    }
}

/** File names carry the save time, so the newest is simply the highest name. */
object ProfileNames {
    private const val PREFIX = "profile-"
    private const val SUFFIX = ".sipt"

    fun forTime(now: Long) = PREFIX + now.toString().padStart(15, '0') + SUFFIX

    fun timeOf(name: String): Long? =
        name.takeIf { it.startsWith(PREFIX) && it.endsWith(SUFFIX) }
            ?.removePrefix(PREFIX)?.removeSuffix(SUFFIX)?.toLongOrNull()

    /**
     * The save time for a new copy. Always later than the newest one there, so a copy from a TV whose clock
     * runs ahead can't stay "newest" and undo what other TVs save after it.
     */
    fun nextTime(now: Long, saved: List<StoredProfile>): Long = maxOf(now, (saved.maxOfOrNull { it.savedAt } ?: 0L) + 1)

    /** Which copies to delete so only the newest [keep] stay. */
    fun toDelete(all: List<StoredProfile>, keep: Int): List<StoredProfile> =
        all.sortedByDescending { it.savedAt }.drop(keep.coerceAtLeast(1))
}

class DriveException(message: String) : IOException(message)

/**
 * Google Drive's appDataFolder: a hidden folder only this app can see, in the signed-in person's own Drive.
 * It doesn't show up in Drive's file list, and the app can't see any of their other files.
 */
class DriveProfileStore(
    private val http: OkHttpClient,
    private val accessToken: suspend () -> String,
    /** Drops the cached access token, so the next request gets a fresh one. */
    private val dropAccessToken: () -> Unit = {},
) : ProfileStore {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun versions(): List<StoredProfile> {
        val url = "$FILES?spaces=appDataFolder&pageSize=100&fields=files(id%2Cname)&q=" +
            java.net.URLEncoder.encode("name contains 'profile-' and trashed = false", "UTF-8")
        val body = call(Request.Builder().url(url).get()).decodeToString()
        val list = json.decodeFromString(FileList.serializer(), body)
        return list.files.mapNotNull { f -> ProfileNames.timeOf(f.name)?.let { StoredProfile(f.id, f.name, it) } }
            .sortedByDescending { it.savedAt }
    }

    override suspend fun read(profile: StoredProfile): ByteArray =
        call(Request.Builder().url("$FILES/${profile.id.safeId()}?alt=media").get())

    override suspend fun save(bytes: ByteArray, now: Long, keep: Int): StoredProfile {
        val name = ProfileNames.forTime(now)
        val metadata = """{"name":"$name","parents":["appDataFolder"]}"""
        val body = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadata.toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .addPart(bytes.toRequestBody("application/octet-stream".toMediaType()))
            .build()
        val reply = call(Request.Builder().url("$UPLOAD?uploadType=multipart&fields=id%2Cname").post(body)).decodeToString()
        val file = json.decodeFromString(DriveFile.serializer(), reply)
        val saved = StoredProfile(file.id, file.name, now)
        // Older copies beyond the newest few are removed. A failure here only leaves an extra copy.
        runCatching { ProfileNames.toDelete(versions(), keep).forEach { delete(it) } }
        return saved
    }

    override suspend fun deleteAll() {
        versions().forEach { delete(it) }
    }

    private suspend fun delete(profile: StoredProfile) {
        call(Request.Builder().url("$FILES/${profile.id.safeId()}").delete(), allowEmpty = true)
    }

    private suspend fun call(builder: Request.Builder, allowEmpty: Boolean = false, retry: Boolean = true): ByteArray = withContext(Dispatchers.IO) {
        val request = builder.header("Authorization", "Bearer ${accessToken()}").build()
        val result: ByteArray? = http.newCall(request).execute().use { response ->
            when {
                // An access token can stop working early; one fresh token is tried before giving up.
                response.code == 401 && retry -> null
                response.code == 401 -> throw SignedOutException()
                response.code == 403 -> throw DriveException("Google Drive refused access. Sign in again and allow the app's Drive folder.")
                response.code == 404 -> throw DriveException("The saved profile wasn't found in Google Drive")
                !response.isSuccessful -> throw DriveException("Google Drive isn't answering (HTTP ${response.code})")
                else -> {
                    val bytes = response.body?.bytes() ?: ByteArray(0)
                    if (bytes.isEmpty() && !allowEmpty) throw DriveException("Google Drive sent back nothing")
                    bytes
                }
            }
        }
        result ?: run {
            dropAccessToken()
            call(builder, allowEmpty, retry = false)
        }
    }

    /** Drive ids are letters, digits, - and _ only; anything else is refused rather than put in an address. */
    private fun String.safeId(): String {
        require(isNotEmpty() && all { it.isLetterOrDigit() || it == '-' || it == '_' }) { "Unexpected Drive file id" }
        return this
    }

    @Serializable private data class FileList(val files: List<DriveFile> = emptyList())
    @Serializable private data class DriveFile(val id: String, val name: String = "")

    private companion object {
        const val FILES = "https://www.googleapis.com/drive/v3/files"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"
    }
}
