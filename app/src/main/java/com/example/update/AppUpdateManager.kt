package com.example.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val tagName: String,
    val versionCode: Long,
    val downloadUrl: String
)

sealed interface UpdateDownloadStatus {
    data object Idle : UpdateDownloadStatus
    data class Downloading(val progressFraction: Float?) : UpdateDownloadStatus
    data object Installing : UpdateDownloadStatus
    data class Failed(val reason: String) : UpdateDownloadStatus
}

object AppUpdateManager {
    // Replace USERNAME with your GitHub username when publishing releases to myapp-update.
    const val GITHUB_UPDATE_OWNER = "USERNAME"
    const val GITHUB_UPDATE_REPO = "myapp-update"
    private const val UPDATE_ASSET_NAME = "update.apk"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    fun canInstallUnknownApps(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    fun buildUnknownAppsSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
        }
    }

    suspend fun checkForUpdate(context: Context): AppUpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val installedVersionCode = getInstalledVersionCode(context) ?: return@withContext null
            val url = "https://api.github.com/repos/$GITHUB_UPDATE_OWNER/$GITHUB_UPDATE_REPO/releases/latest"
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "MewChat-Android")
                .get()
                .build()

            val bodyString = httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                response.body?.string().orEmpty()
            }
            if (bodyString.isBlank()) return@withContext null

            val json = JSONObject(bodyString)
            val tagName = json.optString("tag_name", "").trim()
            val remoteVersionCode = parseTagVersion(tagName) ?: return@withContext null
            if (remoteVersionCode <= installedVersionCode) return@withContext null

            val assets = json.optJSONArray("assets") ?: return@withContext null
            var apkDownloadUrl: String? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                if (asset.optString("name", "").equals(UPDATE_ASSET_NAME, ignoreCase = true)) {
                    val candidate = asset.optString("browser_download_url", "").trim()
                    if (candidate.isNotBlank()) {
                        apkDownloadUrl = candidate
                        break
                    }
                }
            }
            val finalUrl = apkDownloadUrl ?: return@withContext null
            AppUpdateInfo(
                tagName = tagName,
                versionCode = remoteVersionCode,
                downloadUrl = finalUrl
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // If offline or any error happens, silently ignore and never crash.
            null
        }
    }

    fun downloadAndInstallApk(
        context: Context,
        updateInfo: AppUpdateInfo
    ): Flow<UpdateDownloadStatus> = flow {
        val appContext = context.applicationContext
        val downloadManager = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
        if (downloadManager == null) {
            emit(UpdateDownloadStatus.Failed("DownloadManager unavailable"))
            return@flow
        }

        val downloadDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        if (downloadDir == null) {
            emit(UpdateDownloadStatus.Failed("Download directory unavailable"))
            return@flow
        }
        if (!downloadDir.exists()) {
            downloadDir.mkdirs()
        }
        val targetFile = File(downloadDir, UPDATE_ASSET_NAME)
        if (targetFile.exists()) {
            targetFile.delete()
        }

        val downloadId = runCatching {
            val request = DownloadManager.Request(Uri.parse(updateInfo.downloadUrl))
                .setTitle("Mew Chat (${updateInfo.tagName})")
                .setDescription("নতুন আপডেট ডাউনলোড হচ্ছে…")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(
                    appContext,
                    Environment.DIRECTORY_DOWNLOADS,
                    UPDATE_ASSET_NAME
                )
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
            downloadManager.enqueue(request)
        }.getOrNull()

        if (downloadId == null) {
            emit(UpdateDownloadStatus.Failed("Could not start download"))
            return@flow
        }

        emit(UpdateDownloadStatus.Downloading(progressFraction = null))

        while (true) {
            delay(350L)
            val query = DownloadManager.Query().setFilterById(downloadId)
            val snapshot = runCatching {
                downloadManager.query(query)?.use { cursor ->
                    if (!cursor.moveToFirst()) return@use null
                    val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    val downloadedIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else DownloadManager.STATUS_FAILED
                    val downloaded = if (downloadedIdx >= 0) cursor.getLong(downloadedIdx) else 0L
                    val total = if (totalIdx >= 0) cursor.getLong(totalIdx) else -1L
                    Triple(status, downloaded, total)
                }
            }.getOrNull()

            if (snapshot == null) {
                emit(UpdateDownloadStatus.Failed("Download interrupted"))
                return@flow
            }

            val (status, downloaded, total) = snapshot
            when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    emit(UpdateDownloadStatus.Installing)
                    val launched = launchApkInstaller(appContext, targetFile)
                    if (!launched) {
                        emit(UpdateDownloadStatus.Failed("Installer could not be opened"))
                    }
                    return@flow
                }

                DownloadManager.STATUS_FAILED -> {
                    emit(UpdateDownloadStatus.Failed("Download failed"))
                    return@flow
                }

                else -> {
                    val frac = if (total > 0L) {
                        (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    } else null
                    emit(UpdateDownloadStatus.Downloading(frac))
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        return runCatching {
            if (!apkFile.exists()) return@runCatching false
            val authority = "${context.packageName}.fileprovider"
            val apkUri = FileProvider.getUriForFile(context, authority, apkFile)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            true
        }.getOrDefault(false)
    }

    private fun getInstalledVersionCode(context: Context): Long? {
        return runCatching {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            PackageInfoCompat.getLongVersionCode(pkgInfo)
        }.getOrNull()
    }

    internal fun parseTagVersion(tagName: String): Long? {
        val match = Regex("(\\d+)").find(tagName) ?: return null
        return match.groupValues.getOrNull(1)?.toLongOrNull()
    }
}
