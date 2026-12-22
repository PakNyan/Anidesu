package id.shisen.app.data.amv

import java.util.Locale

/**
 * Menghasilkan perintah & skrip shell FFmpeg nyata dari EDL JSON untuk perakitan AMV otomatis
 * (trim, speed ramp, crop 9:16 sesuai crop_focus, concat, dan mux trek musik).
 */
object AmvFfmpegExporter {
    fun buildShellScript(
        edl: AmvEdl,
        inputVideoPlaceholder: String = "input_anime.mp4",
        inputMusicPlaceholder: String? = "music_track.mp3",
        outputFileName: String = "amv_output.mp4"
    ): String {
        val ratio = when (edl.aspectRatio) {
            "16:9" -> AmvAspectRatio.LANDSCAPE_16_9
            "1:1" -> AmvAspectRatio.SQUARE_1_1
            else -> AmvAspectRatio.VERTICAL_9_16
        }
        val sb = StringBuilder()
        sb.appendLine("#!/usr/bin/env bash")
        sb.appendLine("set -euo pipefail")
        sb.appendLine("# Shisen / Anidesu AMV Studio — Generated FFmpeg Script")
        sb.appendLine("# Project: ${edl.projectTitle.ifBlank { "Anidesu AMV" }} | BPM: ${edl.bpm} | Ratio: ${edl.aspectRatio} | Spoiler-Free: ${edl.spoilerFree}")
        sb.appendLine()
        sb.appendLine("INPUT_VIDEO=\"\${1:-$inputVideoPlaceholder}\"")
        if (inputMusicPlaceholder != null) {
            sb.appendLine("INPUT_AUDIO=\"\${2:-$inputMusicPlaceholder}\"")
            sb.appendLine("OUTPUT_FILE=\"\${3:-$outputFileName}\"")
        } else {
            sb.appendLine("OUTPUT_FILE=\"\${2:-$outputFileName}\"")
        }
        sb.appendLine()

        val filterParts = ArrayList<String>()
        val concatInputs = ArrayList<String>()

        edl.cuts.forEachIndexed { idx, cut ->
            val start = formatSec(cut.startSec)
            val end = formatSec(cut.endSec)
            val speed = cut.speedFactor.coerceIn(0.4, 2.5)
            val cropExpr = buildCropFilter(ratio, cut.cropFocus)
            val flashFade = if (cut.transition == "flash_white") {
                ",fade=t=in:st=0:d=0.10:color=white"
            } else ""
            val speedExpr = if (kotlin.math.abs(speed - 1.0) > 0.04) {
                "setpts=${formatSec(1.0 / speed)}*(PTS-STARTPTS)"
            } else {
                "setpts=PTS-STARTPTS"
            }
            filterParts.add(
                "[0:v]trim=start=$start:end=$end,$speedExpr,$cropExpr,setsar=1,fps=30$flashFade[v$idx]"
            )
            concatInputs.add("[v$idx]")
        }

        val concatFilter = "${concatInputs.joinToString("")}concat=n=${edl.cuts.size}:v=1:a=0[vout]"
        filterParts.add(concatFilter)

        sb.appendLine("ffmpeg -y \\")
        sb.appendLine("  -i \"\$INPUT_VIDEO\" \\")
        if (inputMusicPlaceholder != null) {
            sb.appendLine("  -i \"\$INPUT_AUDIO\" \\")
        }
        sb.appendLine("  -filter_complex \"${filterParts.joinToString(";")}\" \\")
        sb.appendLine("  -map \"[vout]\" \\")
        if (inputMusicPlaceholder != null) {
            sb.appendLine("  -map 1:a -shortest -c:a aac -b:a 192k \\")
        }
        sb.appendLine("  -c:v libx264 -preset medium -crf 18 -pix_fmt yuv420p \\")
        sb.appendLine("  \"\$OUTPUT_FILE\"")
        sb.appendLine("echo \"Selesai render AMV: \$OUTPUT_FILE\"")
        return sb.toString()
    }

    private fun buildCropFilter(ratio: AmvAspectRatio, cropFocus: String): String {
        val w = ratio.width
        val h = ratio.height
        val xExpr = when (cropFocus.lowercase(Locale.US)) {
            "left" -> "0"
            "right" -> "iw-$w"
            else -> "(iw-$w)/2"
        }
        val yExpr = when (cropFocus.lowercase(Locale.US)) {
            "upper_center" -> "max(0,(ih-$h)*0.2)"
            "lower_center" -> "max(0,(ih-$h)*0.8)"
            else -> "(ih-$h)/2"
        }
        return "scale=$w:$h:force_original_aspect_ratio=increase,crop=$w:$h:$xExpr:$yExpr"
    }

    private fun formatSec(value: Double): String = String.format(Locale.US, "%.2f", value)
}
