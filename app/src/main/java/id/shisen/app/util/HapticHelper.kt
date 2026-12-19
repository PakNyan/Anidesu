package id.shisen.app.util

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View

object HapticHelper {
    private fun canVibrate(context: Context?): Boolean {
        return context != null && AppSettings.isHapticEnabled(context)
    }

    fun light(context: Context?, view: View? = null) {
        val ctx = context ?: return
        if (!canVibrate(ctx)) return
        if (view != null) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            return
        }
        vibrateMs(ctx, 12L, 60)
    }

    fun medium(context: Context?, view: View? = null) {
        val ctx = context ?: return
        if (!canVibrate(ctx)) return
        if (view != null) {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            return
        }
        vibrateMs(ctx, 22L, 120)
    }

    fun confirm(context: Context?) {
        val ctx = context ?: return
        if (!canVibrate(ctx)) return
        vibrateMs(ctx, 30L, 180)
    }

    private fun vibrateMs(context: Context, ms: Long, amplitude: Int) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(ms, amplitude.coerceIn(1, 255)))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(ms)
            }
        } catch (_: Throwable) {
        }
    }
}
