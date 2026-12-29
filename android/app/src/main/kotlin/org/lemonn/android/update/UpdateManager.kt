// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.lemonn.android.MainActivity
import org.lemonn.android.R
import org.lemonn.android.audio.HapticCue
import org.lemonn.android.audio.LemonnSound
import org.lemonn.android.audio.SoundCue
import org.lemonn.android.notify.ConversionNotifier
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

data class ApkAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val sha256Hex: String?,
)

internal data class RawReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val digest: String?,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class NoApkInRelease(val tagName: String) : UpdateState
    data class Downloading(val version: String, val progressPercent: Int) : UpdateState
    data class ReadyToInstall(val version: String, val apkFile: File) : UpdateState
    data class Installing(val version: String, val apkFile: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

/**
 * Checks GitHub Releases for a newer Android APK, downloads it in the background
 * with strict HTTPS + GitHub host checks + SHA-256 & package-name verification,
 * posts a notification, and hands off to Android's package installer on tap.
 *
 * File conversions never use the network — only this updater does.
 */
object UpdateManager {
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/Radityaa06/Lemonn/releases/latest"
    private const val PREFS_NAME = "lemonn_updates"
    private const val KEY_LAST_CHECK_MS = "last_check_ms"
    private const val AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L // 6 hours
    private const val MAX_APK_BYTES = 300L * 1024L * 1024L
    private const val MAX_REDIRECTS = 5
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    private const val CHANNEL_ID = "lemonn_updates"
    private const val NOTIFICATION_ID = 3001
    const val EXTRA_INSTALL_UPDATE_PATH = "org.lemonn.android.EXTRA_INSTALL_UPDATE_PATH"

    private val ALLOWED_EXACT_HOSTS = setOf(
        "api.github.com",
        "github.com",
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    @Volatile
    private var busy = false

    fun currentVersionName(context: Context): String {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            info.versionName ?: "1.0"
        }.getOrDefault("1.0")
    }

    fun statusLabel(state: UpdateState, currentVersion: String): String = when (state) {
        UpdateState.Idle -> "Check now (v$currentVersion)"
        UpdateState.Checking -> "Checking…"
        is UpdateState.UpToDate -> "Up to date (v${state.currentVersion})"
        is UpdateState.NoApkInRelease -> "No APK in ${state.tagName} yet"
        is UpdateState.Downloading -> if (state.progressPercent in 0..100) {
            "Downloading ${state.progressPercent}%…"
        } else {
            "Downloading ${state.version}…"
        }
        is UpdateState.ReadyToInstall -> "Tap to install ${state.version}"
        is UpdateState.Installing -> "Installing ${state.version}…"
        is UpdateState.Error -> state.message
    }

    fun checkAndDownloadIfAvailable(context: Context, userInitiated: Boolean) {
        val appCtx = context.applicationContext
        if (busy) return
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!userInitiated) {
            val last = prefs.getLong(KEY_LAST_CHECK_MS, 0L)
            if (now - last < AUTO_CHECK_INTERVAL_MS) return
        }

        busy = true
        _state.value = UpdateState.Checking
        scope.launch {
            try {
                prefs.edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis()).apply()
                val currentVersion = currentVersionName(appCtx)
                val releaseJson = fetchLatestReleaseJson(currentVersion)
                val tagName = releaseJson.optString("tag_name", "").trim()
                if (tagName.isEmpty()) {
                    _state.value = UpdateState.Error("No release tag found")
                    return@launch
                }

                if (!isNewerVersion(tagName, currentVersion)) {
                    clearOldApks(appCtx)
                    _state.value = UpdateState.UpToDate(currentVersion)
                    return@launch
                }

                val assets = releaseJson.optJSONArray("assets") ?: JSONArray()
                val apkAsset = selectApkAsset(assets)
                if (apkAsset == null) {
                    _state.value = UpdateState.NoApkInRelease(tagName)
                    return@launch
                }

                if (!isAllowedHttpsUrl(apkAsset.downloadUrl)) {
                    _state.value = UpdateState.Error("Blocked untrusted update URL")
                    return@launch
                }

                val updatesDir = File(appCtx.cacheDir, "updates").apply { mkdirs() }
                val safeName = sanitizeApkName(apkAsset.name)
                val targetFile = File(updatesDir, safeName)

                // Reuse already downloaded & verified APK if present.
                if (targetFile.isFile && targetFile.length() > 0L) {
                    val matchesHash = apkAsset.sha256Hex == null ||
                        computeSha256Hex(targetFile).equals(apkAsset.sha256Hex, ignoreCase = true)
                    if (matchesHash && verifyApkMatchesApp(appCtx, targetFile)) {
                        _state.value = UpdateState.ReadyToInstall(tagName, targetFile)
                        notifyReady(appCtx, tagName, targetFile)
                        return@launch
                    }
                }

                clearOldApks(appCtx)
                val partFile = File(updatesDir, "$safeName.part")
                _state.value = UpdateState.Downloading(tagName, 0)
                notifyProgress(appCtx, tagName, 0)

                val downloaded = downloadFileStrict(
                    urlString = apkAsset.downloadUrl,
                    destPart = partFile,
                    expectedBytes = apkAsset.sizeBytes,
                    userAgent = "Lemonn-Android/$currentVersion",
                ) { percent ->
                    _state.value = UpdateState.Downloading(tagName, percent)
                    notifyProgress(appCtx, tagName, percent)
                }

                if (apkAsset.sha256Hex != null &&
                    !downloaded.sha256Hex.equals(apkAsset.sha256Hex, ignoreCase = true)
                ) {
                    partFile.delete()
                    clearProgressNotification(appCtx)
                    _state.value = UpdateState.Error("Update checksum mismatch")
                    return@launch
                }

                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }

                if (!verifyApkMatchesApp(appCtx, targetFile)) {
                    targetFile.delete()
                    clearProgressNotification(appCtx)
                    _state.value = UpdateState.Error("Invalid APK package")
                    return@launch
                }

                _state.value = UpdateState.ReadyToInstall(tagName, targetFile)
                notifyReady(appCtx, tagName, targetFile)
            } catch (e: Exception) {
                clearProgressNotification(appCtx)
                _state.value = if (userInitiated) {
                    UpdateState.Error("Update check failed")
                } else {
                    UpdateState.Idle
                }
            } finally {
                busy = false
            }
        }
    }

    /**
     * Launches Android's package installer for a verified local APK.
     * On Android 8+, prompts once for "Install unknown apps" if not yet granted.
     */
    fun installUpdate(context: Context, apkFile: File) {
        if (!apkFile.isFile || !isInsideUpdatesDir(context, apkFile)) {
            Toast.makeText(context, "Update file not found. Tap to download again.", Toast.LENGTH_SHORT).show()
            _state.value = UpdateState.Idle
            return
        }

        if (!context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            Toast.makeText(
                context,
                "Allow 'Install unknown apps' for Lemonn, then tap Install again.",
                Toast.LENGTH_LONG,
            ).show()
            runCatching { context.startActivity(permIntent) }
            return
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val currentTag = when (val s = _state.value) {
            is UpdateState.ReadyToInstall -> s.version
            is UpdateState.Installing -> s.version
            else -> apkFile.nameWithoutExtension
        }
        _state.value = UpdateState.Installing(currentTag, apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(installIntent) }
            .onFailure {
                _state.value = UpdateState.ReadyToInstall(currentTag, apkFile)
                Toast.makeText(context, "Could not open installer.", Toast.LENGTH_SHORT).show()
            }
    }

    /** Restores Installing -> ReadyToInstall if the user returns from Android's installer without completing it. */
    fun resetInstallingIfCancelled() {
        val current = _state.value
        if (current is UpdateState.Installing) {
            _state.value = UpdateState.ReadyToInstall(current.version, current.apkFile)
        }
    }

    private fun isInsideUpdatesDir(context: Context, file: File): Boolean {
        val updatesDir = File(context.cacheDir, "updates").canonicalFile
        val target = file.canonicalFile
        return target.path.startsWith(updatesDir.path + File.separator)
    }

    private fun verifyApkMatchesApp(context: Context, apkFile: File): Boolean {
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        }.getOrNull() ?: return false
        return info.packageName == context.packageName
    }

    private fun fetchLatestReleaseJson(currentVersion: String): JSONObject {
        val conn = openStrictConnection(LATEST_RELEASE_API, "Lemonn-Android/$currentVersion")
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("GitHub API returned HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            return JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    private data class DownloadSummary(val bytes: Long, val sha256Hex: String)

    private fun downloadFileStrict(
        urlString: String,
        destPart: File,
        expectedBytes: Long,
        userAgent: String,
        onProgress: (Int) -> Unit,
    ): DownloadSummary {
        var currentUrl = urlString
        var redirects = 0
        while (true) {
            if (!isAllowedHttpsUrl(currentUrl)) {
                throw SecurityException("Disallowed update URL")
            }
            val conn = openStrictConnection(currentUrl, userAgent)
            val code = conn.responseCode
            if (code in 301..308) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank() || ++redirects > MAX_REDIRECTS) {
                    throw IllegalStateException("Too many redirects")
                }
                currentUrl = URI(currentUrl).resolve(location).toString()
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("Download failed with HTTP $code")
            }
            try {
                val total = if (conn.contentLengthLong > 0L) conn.contentLengthLong else expectedBytes
                val digest = MessageDigest.getInstance("SHA-256")
                var written = 0L
                var lastNotifiedPct = -1
                conn.inputStream.use { input ->
                    FileOutputStream(destPart).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            written += read
                            if (written > MAX_APK_BYTES) {
                                throw IllegalStateException("APK exceeds maximum allowed size")
                            }
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            if (total > 0L) {
                                val pct = ((written * 100L) / total).toInt().coerceIn(0, 99)
                                if (pct >= lastNotifiedPct + 5) {
                                    lastNotifiedPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                if (written <= 0L) throw IllegalStateException("Empty APK download")
                val hex = digest.digest().joinToString("") { "%02x".format(it) }
                return DownloadSummary(written, hex)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun openStrictConnection(urlString: String, userAgent: String): HttpURLConnection {
        if (!isAllowedHttpsUrl(urlString)) {
            throw SecurityException("Only HTTPS GitHub URLs are allowed")
        }
        val conn = URL(urlString).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.setRequestProperty("User-Agent", userAgent)
        return conn
    }

    private fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun clearOldApks(context: Context) {
        val dir = File(context.cacheDir, "updates")
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun sanitizeApkName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
        return if (base.endsWith(".apk", ignoreCase = true)) base else "$base.apk"
    }

    private fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "App updates",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Notifies you when a new Lemonn APK finishes downloading."
        }
        nm.createNotificationChannel(channel)
    }

    private fun notifyProgress(context: Context, version: String, percent: Int) {
        if (!ConversionNotifier.canPost(context)) return
        ensureChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Downloading Lemonn $version")
            .setContentText(if (percent > 0) "$percent% downloaded" else "Starting download…")
            .setProgress(100, percent.coerceIn(0, 100), percent <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    private fun notifyReady(context: Context, version: String, apkFile: File) {
        if (!ConversionNotifier.canPost(context)) return
        ensureChannel(context)
        val installIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_INSTALL_UPDATE_PATH, apkFile.absolutePath)
        }
        val pending = PendingIntent.getActivity(
            context,
            3001,
            installIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Lemonn $version is ready")
            .setContentText("Tap to install the update.")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setOngoing(false)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            LemonnSound.play(SoundCue.NOTIFY, HapticCue.LIGHT_TICK)
        }
    }

    private fun clearProgressNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID)
    }

    // --- Pure-Kotlin testable helpers ---

    internal fun normalizeVersion(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
            .substringBefore('-').substringBefore('+')
        if (cleaned.isEmpty()) return emptyList()
        return cleaned.split('.').map { it.toIntOrNull() ?: 0 }
    }

    internal fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val remote = normalizeVersion(remoteTag)
        val local = normalizeVersion(currentVersion)
        if (remote.isEmpty()) return false
        val maxLen = maxOf(remote.size, local.size)
        for (i in 0 until maxLen) {
            val r = remote.getOrElse(i) { 0 }
            val l = local.getOrElse(i) { 0 }
            if (r != l) return r > l
        }
        return false
    }

    internal fun isAllowedHttpsUrl(urlString: String): Boolean {
        val uri = runCatching { URI(urlString) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        return host in ALLOWED_EXACT_HOSTS || host.endsWith(".githubusercontent.com")
    }

    internal fun selectApkAsset(assets: JSONArray): ApkAsset? {
        val raw = mutableListOf<RawReleaseAsset>()
        for (i in 0 until assets.length()) {
            val obj = assets.optJSONObject(i) ?: continue
            raw.add(
                RawReleaseAsset(
                    name = obj.optString("name", ""),
                    downloadUrl = obj.optString("browser_download_url", ""),
                    sizeBytes = obj.optLong("size", 0L),
                    digest = obj.optString("digest", "").takeIf { it.isNotBlank() },
                ),
            )
        }
        return selectApkAssetFromList(raw)
    }

    internal fun selectApkAssetFromList(assets: List<RawReleaseAsset>): ApkAsset? {
        val candidates = assets.mapNotNull { asset ->
            if (!asset.name.endsWith(".apk", ignoreCase = true) || asset.downloadUrl.isBlank()) {
                return@mapNotNull null
            }
            val rawDigest = asset.digest?.trim().orEmpty()
            val sha256 = if (rawDigest.startsWith("sha256:", ignoreCase = true)) {
                rawDigest.substringAfter(':').trim().takeIf { it.length == 64 }
            } else {
                null
            }
            ApkAsset(
                name = asset.name,
                downloadUrl = asset.downloadUrl,
                sizeBytes = asset.sizeBytes,
                sha256Hex = sha256,
            )
        }
        return candidates.firstOrNull { it.name.contains("universal", ignoreCase = true) }
            ?: candidates.firstOrNull { it.name.contains("release", ignoreCase = true) }
            ?: candidates.firstOrNull()
    }
}
