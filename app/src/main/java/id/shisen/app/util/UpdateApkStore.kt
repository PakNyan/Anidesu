package id.shisen.app.util

import android.content.Context
import java.io.File

object UpdateApkStore {
    private const val PREF_NAME = "menatap_update_prefs"
    private const val KEY_PENDING_APK_PATH = "pending_update_apk_path"

    fun savePendingApkPath(context: Context, path: String) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING_APK_PATH, path)
            .apply()
    }

    fun getPendingApkPath(context: Context): String? {
        return context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PENDING_APK_PATH, null)
    }

    fun clearPendingApkPath(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PENDING_APK_PATH)
            .apply()
    }

    fun getUpdatesDir(context: Context): File {
        val dir = File(context.cacheDir, "updates")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun cleanupOldUpdates(context: Context) {
        try {
            val dir = File(context.cacheDir, "updates")
            if (dir.exists()) {
                dir.listFiles()?.forEach { it.delete() }
            }
            clearPendingApkPath(context)
        } catch (_: Throwable) {
        }
    }
}
