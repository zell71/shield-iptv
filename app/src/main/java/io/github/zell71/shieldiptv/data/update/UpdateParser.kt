package io.github.zell71.shieldiptv.data.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** A release on GitHub that carries an APK and the version.json that describes it. */
data class ReleaseInfo(
    val tag: String,
    val name: String,
    val prerelease: Boolean,
    val apkUrl: String,
    val apkSize: Long,
    val versionUrl: String,
)

/** What version.json says: the build's number and name, and the APK's SHA-256. */
data class VersionInfo(val versionCode: Int, val versionName: String, val sha256: String)

/** Reads GitHub's releases list and the version.json that the build attaches. */
object UpdateParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Newest first, as GitHub lists them. Drafts and releases without both files are left out. */
    fun parseReleases(body: String): List<ReleaseInfo> {
        val list = json.parseToJsonElement(body) as? JsonArray ?: return emptyList()
        return list.mapNotNull { item ->
            val o = item as? JsonObject ?: return@mapNotNull null
            if (o.bool("draft") == true) return@mapNotNull null
            val assets = (o["assets"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            val apk = assets.firstOrNull { it.text("name")?.endsWith(".apk") == true } ?: return@mapNotNull null
            val version = assets.firstOrNull { it.text("name") == "version.json" } ?: return@mapNotNull null
            val apkUrl = apk.text("browser_download_url")?.takeIf(::isGitHubDownload) ?: return@mapNotNull null
            val versionUrl = version.text("browser_download_url")?.takeIf(::isGitHubDownload) ?: return@mapNotNull null
            ReleaseInfo(
                tag = o.text("tag_name") ?: return@mapNotNull null,
                name = o.text("name")?.takeIf { it.isNotBlank() } ?: o.text("tag_name").orEmpty(),
                prerelease = o.bool("prerelease") == true,
                apkUrl = apkUrl,
                apkSize = (apk["size"] as? JsonPrimitive)?.longOrNull ?: 0,
                versionUrl = versionUrl,
            )
        }
    }

    fun parseVersion(body: String): VersionInfo? {
        val o = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
        val code = (o["versionCode"] as? JsonPrimitive)?.intOrNull ?: return null
        val sha = o.text("sha256")?.lowercase()?.takeIf { it.matches(Regex("[0-9a-f]{64}")) } ?: return null
        return VersionInfo(code, o.text("versionName") ?: code.toString(), sha)
    }

    /** Only files GitHub itself serves for this kind of release, over HTTPS. */
    fun isGitHubDownload(url: String): Boolean =
        url.startsWith("https://github.com/") && url.contains("/releases/download/")

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.bool(key: String) = (this[key] as? JsonPrimitive)?.booleanOrNull
}
