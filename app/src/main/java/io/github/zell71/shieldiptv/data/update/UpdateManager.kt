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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
    /** Whether test builds are offered as well as full releases. */
    val includeTests: Boolean = false,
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
    private val _state = MutableStateFlow(
        UpdateUiState(checkedAt = prefs.getLong(KEY_CHECKED, 0).takeIf { it > 0 }, includeTests = prefs.getBoolean(KEY_TESTS, false))
    )
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private var found: Pair<ReleaseInfo, VersionInfo>? = null
    private var job: Job? = null

    /** On launch: clears away a download that's no longer needed, then looks again if it's time to. */
    fun checkIfDue() {
        scope.launch {
            deleteOldDownloads()
            if (UpdateSchedule.isDue(prefs.getLong(KEY_CHECKED, 0), prefs.getLong(KEY_FAILED, 0), System.currentTimeMillis())) check()
        }
    }

    /** Offers test builds too, or stops offering them, and looks again straight away. */
    fun setIncludeTests(include: Boolean) {
        prefs.edit().putBoolean(KEY_TESTS, include).apply()
        job?.cancel()
        job = null
        found = null
        _state.update { it.copy(includeTests = include, phase = UpdatePhase.Idle, newVersion = null, message = null) }
        check()
    }

    /** Says in the card why a press led nowhere. */
    fun explain(message: String) = _state.update { it.copy(message = message) }

    fun check() {
        if (job?.isActive == true) return
        job = scope.launch {
            _state.update { it.copy(phase = UpdatePhase.Checking, message = null) }
            try {
                val newest = findNewest(_state.value.includeTests)
                ensureActive()
                val now = System.currentTimeMillis()
                prefs.edit().putLong(KEY_CHECKED, now).remove(KEY_FAILED).apply()
                found = newest
                val phase = if (newest == null) UpdatePhase.UpToDate else UpdatePhase.Available
                _state.update { it.copy(phase = phase, newVersion = newest?.second?.versionName, checkedAt = now) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Only a look that worked counts as today's.
                prefs.edit().putLong(KEY_FAILED, System.currentTimeMillis()).apply()
                _state.update { it.copy(phase = UpdatePhase.Failed, message = "Couldn't reach GitHub to look for updates.") }
            }
        }
    }

    /** Downloads the newer APK and checks it. When it's ready, [installIntent] opens the installer. */
    fun download() {
        val (release, version) = found ?: return
        if (job?.isActive == true) return
        job = scope.launch {
            _state.update { it.copy(phase = UpdatePhase.Downloading, progress = 0f, message = null) }
            try {
                fetchApk(release, version)
                _state.update { it.copy(phase = UpdatePhase.Ready, progress = 1f) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val why = (e as? UpdateException)?.message ?: "The download didn't finish. Check for updates to try again."
                _state.update { it.copy(phase = UpdatePhase.Failed, message = why) }
            }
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

    private suspend fun findNewest(includeTests: Boolean): Pair<ReleaseInfo, VersionInfo>? = withContext(Dispatchers.IO) {
        val candidates = UpdateParser.parseReleases(get("https://api.github.com/repos/$repo/releases?per_page=10"), repo)
            .filter { includeTests || !it.prerelease }
            // One release with a broken file doesn't hide the others.
            .mapNotNull { release ->
                runCatching { UpdateParser.parseVersion(get(release.versionUrl)) }.getOrNull()?.let { release to it }
            }
        UpdateParser.pick(candidates, BuildConfig.VERSION_CODE, includeTests)
    }

    /** A download that's already installed, or was cut short, only takes up space. */
    private suspend fun deleteOldDownloads() = withContext(Dispatchers.IO) {
        val folder = apkFile().parentFile?.takeIf { it.exists() } ?: return@withContext
        if (job?.isActive == true) return@withContext
        val saved = apkFile().takeIf { it.exists() }?.let { archiveInfo(context.packageManager, it.path) }
        if (saved == null || saved.longVersionCode <= BuildConfig.VERSION_CODE) folder.deleteRecursively()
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
                        ensureActive()
                        out.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        done += n
                        if (total > 0) _state.update { it.copy(progress = (done.toFloat() / total).coerceIn(0f, 1f)) }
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
        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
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
        const val KEY_FAILED = "failedAt"
        const val KEY_TESTS = "include_test_builds"
    }
}

class UpdateException(message: String) : Exception(message)
