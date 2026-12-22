package id.shisen.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import id.shisen.app.data.network.HttpClientProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class UpdateReleaseInfo(
    val versionTag: String,
    val releaseNotes: String,
    val downloadUrl: String,
    val assetSizeBytes: Long
)

object AppUpdateManager {
    private const val GITHUB_RELEASES_API =
        "https://api.github.com/repos/asfaraguest/shisen/releases/latest"

    suspend fun checkForUpdate(context: Context): UpdateReleaseInfo? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(GITHUB_RELEASES_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .build()
            HttpClientProvider.getClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string() ?: return@withContext null
                val json = JSONObject(body)
                val tagName = json.optString("tag_name", "").trim()
                val remoteClean = tagName.removePrefix("v").trim()
                val localClean = DeviceUtils.getAppVersionName(context).removePrefix("v").trim()
                if (remoteClean.isEmpty() || compareVersions(remoteClean, localClean) <= 0) {
                    return@withContext null
                }
                val isTv = DeviceUtils.isTvDevice(context)
                val assets = json.optJSONArray("assets") ?: return@withContext null
                var matchedUrl = ""
                var matchedSize = 0L
                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val name = asset.optString("name", "")
                    val url = asset.optString("browser_download_url", "")
                    if (isTv && name.startsWith("shisen-tv-release-") && name.endsWith(".apk")) {
                        matchedUrl = url
                        matchedSize = asset.optLong("size", 0L)
                        break
                    }
                    if (!isTv && name.startsWith("shisen-release-") && name.endsWith(".apk")) {
                        matchedUrl = url
                        matchedSize = asset.optLong("size", 0L)
                        break
                    }
                }
                if (matchedUrl.isEmpty()) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        val name = asset.optString("name", "")
                        if (name.endsWith(".apk")) {
                            matchedUrl = asset.optString("browser_download_url", "")
                            matchedSize = asset.optLong("size", 0L)
                            break
                        }
                    }
                }
                if (matchedUrl.isEmpty()) return@withContext null
                UpdateReleaseInfo(
                    versionTag = tagName,
                    releaseNotes = json.optString("body", "").trim(),
                    downloadUrl = matchedUrl,
                    assetSizeBytes = matchedSize
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun downloadUpdateApk(
        context: Context,
        url: String,
        expectedBytes: Long,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): File? = withContext(Dispatchers.IO) {
        val outFile = File(UpdateApkStore.getUpdatesDir(context), "anidesu_update.apk")
        try {
            if (outFile.exists()) outFile.delete()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .build()
            HttpClientProvider.getClient().newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body ?: return@withContext null
                val total = if (body.contentLength() > 0) body.contentLength() else expectedBytes
                body.byteStream().use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buf = ByteArray(16384)
                        var copied = 0L
                        var read: Int
                        while (input.read(buf).also { read = it } != -1) {
                            if (!coroutineContext.isActive) {
                                outFile.delete()
                                return@withContext null
                            }
                            output.write(buf, 0, read)
                            copied += read
                            onProgress(copied, total)
                        }
                    }
                }
                UpdateApkStore.savePendingApkPath(context, outFile.absolutePath)
                outFile
            }
        } catch (_: Throwable) {
            outFile.delete()
            null
        }
    }

    fun buildInstallIntent(context: Context, apkFile: File): Intent {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun onInstallPermissionResult(context: Context, apkFile: File) {
        if (apkFile.isFile && canRequestPackageInstalls(context)) {
            runCatching {
                context.startActivity(buildInstallIntent(context, apkFile))
            }
        }
    }

    private fun compareVersions(a: String, b: String): Int {
        val aParts = a.split('-', '+')[0].split('.').map { it.toIntOrNull() ?: 0 }
        val bParts = b.split('-', '+')[0].split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(aParts.size, bParts.size)
        for (i in 0 until maxLen) {
            val av = aParts.getOrElse(i) { 0 }
            val bv = bParts.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }
}
