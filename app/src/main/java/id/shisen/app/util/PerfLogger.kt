package id.shisen.app.util

import android.util.Log
import id.shisen.app.BuildConfig

object PerfLogger {
    private const val TAG = "AnidesuPerf"

    fun d(section: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "[$section] $message")
        }
    }

    fun w(section: String, message: String) {
        if (BuildConfig.DEBUG) {
            Log.w(TAG, "[$section] $message")
        }
    }

    fun e(section: String, message: String, t: Throwable? = null) {
        if (BuildConfig.DEBUG) {
            Log.e(TAG, "[$section] $message", t)
        }
    }
}
