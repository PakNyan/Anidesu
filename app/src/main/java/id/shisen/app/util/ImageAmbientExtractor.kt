package id.shisen.app.util

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.get
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ImageAmbientExtractor {
    suspend fun extractAmbientColor(context: Context, imageUrl: String?): Color? {
        if (imageUrl.isNullOrBlank()) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val loader = ImageLoader(context)
                val req = ImageRequest.Builder(context)
                    .data(imageUrl)
                    .allowHardware(false)
                    .size(64, 64)
                    .build()
                val result = loader.execute(req)
                val bitmap = (result as? SuccessResult)?.drawable?.toBitmap() ?: return@runCatching null

                val w = bitmap.width
                val h = bitmap.height
                var rSum = 0L
                var gSum = 0L
                var bSum = 0L
                var count = 0L

                // Sample upper 45% of banner/cover, skipping black letterbox pixels when possible
                val limitY = (h * 0.45).toInt().coerceAtLeast(1)
                var allR = 0L
                var allG = 0L
                var allB = 0L
                var allCount = 0L
                for (y in 0 until limitY) {
                    for (x in 0 until w) {
                        val pixel = bitmap[x, y]
                        val r = (pixel shr 16) and 0xFF
                        val g = (pixel shr 8) and 0xFF
                        val b = pixel and 0xFF
                        allR += r
                        allG += g
                        allB += b
                        allCount++
                        if (r >= 14 || g >= 14 || b >= 14) {
                            rSum += r
                            gSum += g
                            bSum += b
                            count++
                        }
                    }
                }
                if (count == 0L) {
                    if (allCount == 0L) return@runCatching null
                    rSum = allR
                    gSum = allG
                    bSum = allB
                    count = allCount
                }

                val avgR = (rSum / count).toFloat() / 255f
                val avgG = (gSum / count).toFloat() / 255f
                val avgB = (bSum / count).toFloat() / 255f

                // Clamp luminance so icons/text stay legible (max luminance <= 0.38)
                val luminance = 0.2126f * avgR + 0.7152f * avgG + 0.0722f * avgB
                val scale = if (luminance > 0.38f) 0.38f / luminance else 1.0f
                Color(
                    red = (avgR * scale).coerceIn(0.04f, 0.42f),
                    green = (avgG * scale).coerceIn(0.04f, 0.42f),
                    blue = (avgB * scale).coerceIn(0.06f, 0.46f),
                    alpha = 1.0f
                )
            }.getOrNull()
        }
    }
}
