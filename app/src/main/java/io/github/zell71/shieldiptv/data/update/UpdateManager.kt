package io.github.zell71.shieldiptv.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import io.github.zell71.shieldiptv.BuildConfig
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

enum class UpdatePhase { Idle, Checking, UpToDate, Available, Downloading, Ready, Failed }

data class UpdateUiState(
    val phase: UpdatePhase = UpdatePhase.Idle,
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val newVersion: String? = null,
    /** From 0 to 1 while downloading. */
    val progress: Float = 0f,
    val message: String? = null,
    val checkedAt: Long? = null,
)

/**
 * Updates the app from this project's GitHub releases. It looks once a day (and when you ask),
 * downloads a newer APK only when you say so, checks its SHA-256 and that it's signed with the
 * same key as the app that's installed, then opens Android's installer for you to confirm.
 * It talks only to GitHub and sends nothing about you.
 */
class UpdateManager(
    private val context: Context,
    private val http: OkHttpClient,
    private val scope: CoroutineScope,
    private val repo: String = BuildConfig.UPDATE_REPO,
) {
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(UpdateUiState(checkedAt = prefs.getLong(KEY_CHECKED, 0).takeIf { it > 0 }))
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private var found: Pair<ReleaseInfo, VersionInfo>? = null
    private var job: Job? = null

    /** On launch: looks again only if the last look was over a day ago. */
    fun checkIfDue() {
        val last = prefs.getLong(KEY_CHECKED, 0)
        if (System.currentTimeMillis() - last > DAY_MS) check()
    }

    fun check() {
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = _state.value.copy(phase = UpdatePhase.Checking, message = null)
            val result = runCatching { findNewest() }
            val now = System.currentTimeMillis()
            prefs.edit().putLong(KEY_CHECKED, now).apply()
            _state.value = result.fold(
                onSuccess = { newest ->
                    found = newest
                    if (newest == null) {
                        _state.value.copy(phase = UpdatePhase.UpToDate, newVersion = null, checkedAt = now)
                    } else {
                        _state.value.copy(phase = UpdatePhase.Available, newVersion = newest.second.versionName, checkedAt = now)
                    }
                },
                onFailure = { _state.value.copy(phase = UpdatePhase.Failed, message = "Couldn't reach GitHub to look for updates.", checkedAt = now) },
            )
        }
    }

    /** Downloads the newer APK and checks it. When it's ready, [installIntent] opens the installer. */
    fun download() {
        val (release, version) = found ?: return
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = _state.value.copy(phase = UpdatePhase.Downloading, progress = 0f, message = null)
            val result = runCatching { fetchApk(release, version) }
            _state.value = result.fold(
                onSuccess = { _state.value.copy(phase = UpdatePhase.Ready, progress = 1f) },
                onFailure = { _state.value.copy(phase = UpdatePhase.Failed, message = it.message ?: "The download didn't finish.") },
            )
        }
    }

    /** Whether Android lets this app hand an APK to its installer. You allow it once in Settings. */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** The Settings page where you allow this app to install updates. Some TVs don't have it. */
    fun allowInstallsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Opens Android's installer on the checked APK. Android always asks you to confirm. */
    fun installIntent(): Intent? {
        val file = apkFile().takeIf { it.exists() } ?: return null
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private suspend fun findNewest(): Pair<ReleaseInfo, VersionInfo>? = withContext(Dispatchers.IO) {
        val releases = UpdateParser.parseReleases(get("https://api.github.com/repos/$repo/releases?per_page=10"))
        for (release in releases) {
            val version = UpdateParser.parseVersion(get(release.versionUrl)) ?: continue
            return@withContext if (version.versionCode > BuildConfig.VERSION_CODE) release to version else null
        }
        null
    }

    private suspend fun fetchApk(release: ReleaseInfo, version: VersionInfo) = withContext(Dispatchers.IO) {
        val target = apkFile()
        target.parentFile?.mkdirs()
        val part = File(target.parentFile, "update.part")
        val digest = MessageDigest.getInstance("SHA-256")
        http.newCall(Request.Builder().url(release.apkUrl).build()).execute().use { response ->
            if (!response.isSuccessful) throw UpdateException("GitHub answered with error ${response.code}.")
            val body = response.body ?: throw UpdateException("The download was empty.")
            val total = body.contentLength().takeIf { it > 0 } ?: release.apkSize
            body.byteStream().use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        done += n
                        if (total > 0) _state.value = _state.value.copy(progress = (done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        if (sha != version.sha256) {
            part.delete()
            throw UpdateException("The download didn't match what the release lists, so it wasn't kept.")
        }
        checkSameApp(part, version)
        part.renameTo(target)
    }

    /** Refuses an APK that isn't this app, isn't newer, or is signed with a different key. */
    private fun checkSameApp(apk: File, version: VersionInfo) {
        val pm = context.packageManager
        val archive = archiveInfo(pm, apk.path)
        val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val fail = when {
            archive == null -> "The download isn't an app Android can read."
            archive.packageName != context.packageName -> "The download is a different app."
            archive.longVersionCode <= installed.longVersionCode -> "The download isn't newer than this version."
            signers(archive).isEmpty() || signers(archive) != signers(installed) ->
                "This build is signed with a different key, so Android can't install it over this one. " +
                    "Install it by hand once; updates from then on work here."
            archive.longVersionCode != version.versionCode.toLong() -> "The download's version doesn't match the release."
            else -> null
        }
        if (fail != null) {
            apk.delete()
            throw UpdateException(fail)
        }
    }

    @Suppress("DEPRECATION")
    private fun archiveInfo(pm: PackageManager, path: String): PackageInfo? =
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        } else {
            pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
        }

    private fun signers(info: PackageInfo): Set<String> {
        val signing = info.signingInfo ?: return emptySet()
        val certs = if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory
        return certs.orEmpty().map { cert ->
            MessageDigest.getInstance("SHA-256").digest(cert.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun apkFile() = File(context.cacheDir, "updates/update.apk")

    private fun get(url: String): String =
        http.newCall(Request.Builder().url(url).header("Accept", "application/vnd.github+json").build()).execute().use { r ->
            if (!r.isSuccessful) throw UpdateException("GitHub answered with error ${r.code}.")
            r.body?.string().orEmpty()
        }

    private companion object {
        const val KEY_CHECKED = "checkedAt"
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}

class UpdateException(message: String) : Exception(message)
