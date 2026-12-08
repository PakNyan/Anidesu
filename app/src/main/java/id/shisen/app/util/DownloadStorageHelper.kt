package id.shisen.app.util

import android.content.Context
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import kotlin.concurrent.Volatile

object DownloadStorageHelper {
    const val STORAGE_INTERNAL = "internal"
    const val STORAGE_SD = "sd"

    @Volatile
    private var cachedUsedBytes: Long = -1L

    @Volatile
    private var cachedUsedAt: Long = 0L

    fun invalidateUsedBytesCache() {
        cachedUsedBytes = -1L
        cachedUsedAt = 0L
    }

    fun hasAvailableSdCard(context: Context): Boolean = getSdCardRoot(context) != null

    fun getSdCardRoot(context: Context): File? {
        val dirs = context.getExternalFilesDirs(null)
        if (dirs.size < 2) return null
        for (i in 1 until dirs.size) {
            val d = dirs[i] ?: continue
            val state = try {
                Environment.getExternalStorageState(d)
            } catch (_: Throwable) {
                Environment.MEDIA_MOUNTED
            }
            if (state == Environment.MEDIA_MOUNTED) {
                return d
            }
        }
        return null
    }

    fun getEffectiveStorageType(context: Context): String {
        val pref = AppSettings.getDownloadStorageType(context)
        return if (pref == STORAGE_SD && hasAvailableSdCard(context)) STORAGE_SD else STORAGE_INTERNAL
    }

    fun getBaseRoot(context: Context, storageType: String = getEffectiveStorageType(context)): File {
        if (storageType == STORAGE_SD) {
            getSdCardRoot(context)?.let { return File(it, "downloads_root") }
        }
        return File(context.filesDir, "downloads_root")
    }

    fun getMediaCacheDir(context: Context, storageType: String = getEffectiveStorageType(context)): File {
        val dir = File(getBaseRoot(context, storageType), "media_cache")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getSubtitlesDir(context: Context, storageType: String = getEffectiveStorageType(context)): File {
        val dir = File(getBaseRoot(context, storageType), "subtitles")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getSubtitleFile(context: Context, downloadId: String, ext: String): File {
        val safeId = downloadId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(getSubtitlesDir(context), "$safeId$ext")
    }

    fun getFreeSpaceBytes(context: Context, storageType: String): Long {
        return try {
            val root = getBaseRoot(context, storageType)
            if (!root.exists()) root.mkdirs()
            val stat = StatFs(root.absolutePath)
            stat.availableBytes
        } catch (_: Throwable) {
            0L
        }
    }

    fun getUsedBytes(context: Context): Long {
        val now = System.currentTimeMillis()
        if (cachedUsedBytes >= 0 && now - cachedUsedAt < 10_000L) {
            return cachedUsedBytes
        }
        val total = dirSize(getBaseRoot(context, STORAGE_INTERNAL)) +
            (if (hasAvailableSdCard(context)) dirSize(getBaseRoot(context, STORAGE_SD)) else 0L)
        cachedUsedBytes = total
        cachedUsedAt = now
        return total
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        var v = bytes.toDouble()
        var idx = 0
        while (v >= 1024.0 && idx < units.lastIndex) {
            v /= 1024.0
            idx++
        }
        return String.format(Locale.US, if (idx >= 2) "%.1f %s" else "%.0f %s", v, units[idx])
    }

    interface MigrationListener {
        fun onProgress(copiedBytes: Long, totalBytes: Long)
    }

    fun migrateStorage(
        context: Context,
        targetType: String,
        listener: MigrationListener?
    ): Boolean {
        val fromType = if (targetType == STORAGE_SD) STORAGE_INTERNAL else STORAGE_SD
        val srcRoot = getBaseRoot(context, fromType)
        val dstRoot = getBaseRoot(context, targetType)
        if (srcRoot.absolutePath == dstRoot.absolutePath) return true
        if (!srcRoot.exists()) {
            AppSettings.setDownloadStorageType(context, targetType)
            return true
        }
        val totalBytes = dirSize(srcRoot)
        val freeBytes = getFreeSpaceBytes(context, targetType)
        if (totalBytes > 0 && freeBytes < totalBytes + 32L * 1024L * 1024L) {
            return false
        }
        val copied = longArrayOf(0L)
        val ok = copyRecursive(srcRoot, dstRoot) { delta ->
            copied[0] += delta
            listener?.onProgress(copied[0], totalBytes)
        }
        if (ok) {
            deleteRecursive(srcRoot)
            AppSettings.setDownloadStorageType(context, targetType)
            invalidateUsedBytesCache()
        }
        return ok
    }

    private fun copyRecursive(src: File, dst: File, onDelta: (Long) -> Unit): Boolean {
        return try {
            if (src.isDirectory) {
                if (!dst.exists()) dst.mkdirs()
                val children = src.listFiles() ?: return true
                for (child in children) {
                    if (!copyRecursive(child, File(dst, child.name), onDelta)) return false
                }
                true
            } else {
                dst.parentFile?.let { if (!it.exists()) it.mkdirs() }
                FileInputStream(src).use { input ->
                    FileOutputStream(dst).use { output ->
                        val buf = ByteArray(16384)
                        var read: Int
                        while (input.read(buf).also { read = it } != -1) {
                            output.write(buf, 0, read)
                            onDelta(read.toLong())
                        }
                    }
                }
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun deleteRecursive(f: File) {
        if (f.isDirectory) {
            f.listFiles()?.forEach { deleteRecursive(it) }
        }
        f.delete()
    }

    private fun dirSize(f: File): Long {
        if (!f.exists()) return 0L
        if (f.isFile) return f.length()
        var sum = 0L
        f.listFiles()?.forEach { sum += dirSize(it) }
        return sum
    }
}
