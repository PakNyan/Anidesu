package id.shisen.app.data.subtitle

import android.text.Html
import id.shisen.app.data.model.SubtitleCue

object SubtitleParser {
    private val ASS_DIALOGUE_RE = Regex(
        "^\\s*Dialogue:\\s*[^,]*,\\s*([0-9]+:[0-5]?\\d:[0-5]?\\d[,.]\\d+)\\s*,\\s*([0-9]+:[0-5]?\\d:[0-5]?\\d[,.]\\d+)\\s*,[^,]*,[^,]*,[^,]*,[^,]*,[^,]*,[^,]*,(.*)$",
        RegexOption.IGNORE_CASE
    )
    private val ASS_DRAWING_RE = Regex(".*\\{[^}]*\\\\p[1-9](?:\\d*|\\b|(?=[}\\\\])).*", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ASS_TAG_RE = Regex("\\{[^}]*\\}")
    private val HTML_TAG_RE = Regex("<[^>]*>")

    fun parse(rawContent: String?): List<SubtitleCue> {
        if (rawContent.isNullOrBlank()) return emptyList()
        val content = rawContent.replace("\uFEFF", "").replace("\r\n", "\n").replace("\r", "\n")
        val lines = content.split("\n")
        val isAss = lines.take(250).any { it.trim().lowercase().startsWith("dialogue:") }
        return if (isAss) parseAss(lines) else parseVttOrSrt(lines)
    }

    private fun parseAss(lines: List<String>): List<SubtitleCue> {
        val list = ArrayList<SubtitleCue>()
        for (line in lines) {
            val m = ASS_DIALOGUE_RE.matchEntire(line) ?: continue
            val start = parseTimestamp(m.groupValues[1])
            val end = parseTimestamp(m.groupValues[2])
            if (start < 0 || end <= start) continue
            val rawDialogue = m.groupValues[3]
            if (ASS_DRAWING_RE.matches(rawDialogue)) continue
            val text = cleanText(rawDialogue)
            if (text.isNotEmpty()) {
                list.add(SubtitleCue(start, end, text))
            }
        }
        return mergeOverlappingCues(list)
    }

    private fun parseVttOrSrt(lines: List<String>): List<SubtitleCue> {
        val list = ArrayList<SubtitleCue>()
        var start = -1L
        var end = -1L
        val buf = StringBuilder()

        for (i in lines.indices) {
            val line = lines[i].trim()
            if (line.isEmpty()) {
                if (start >= 0 && end > start && buf.isNotEmpty()) {
                    val clean = cleanText(buf.toString())
                    if (clean.isNotEmpty()) list.add(SubtitleCue(start, end, clean))
                }
                start = -1L
                end = -1L
                buf.setLength(0)
                continue
            }

            if (line.contains("-->")) {
                val parts = line.split("-->")
                if (parts.size == 2) {
                    val s = parseTimestamp(parts[0].trim())
                    var endPart = parts[1].trim()
                    val spaceIdx = endPart.indexOf(' ')
                    if (spaceIdx > 0) endPart = endPart.substring(0, spaceIdx).trim()
                    val e = parseTimestamp(endPart)
                    if (s >= 0 && e > s) {
                        if (start >= 0 && end > start && buf.isNotEmpty()) {
                            val clean = cleanText(buf.toString())
                            if (clean.isNotEmpty()) list.add(SubtitleCue(start, end, clean))
                        }
                        buf.setLength(0)
                        start = s
                        end = e
                        continue
                    }
                }
            }

            if (start >= 0) {
                if (line.all { it.isDigit() } && i + 1 < lines.size && lines[i + 1].contains("-->")) {
                    continue
                }
                if (buf.isNotEmpty()) buf.append('\n')
                buf.append(line)
            }
        }

        if (start >= 0 && end > start && buf.isNotEmpty()) {
            val clean = cleanText(buf.toString())
            if (clean.isNotEmpty()) list.add(SubtitleCue(start, end, clean))
        }
        return mergeOverlappingCues(list)
    }

    fun cleanText(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        var t = ASS_TAG_RE.replace(raw, "")
            .replace("\\N", "\n")
            .replace("\\n", "\n")
            .replace("\\h", " ")
        t = HTML_TAG_RE.replace(t, "")
        t = try {
            Html.fromHtml(t.replace("\n", "<br>"), Html.FROM_HTML_MODE_LEGACY).toString()
        } catch (_: Throwable) {
            t.replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
        }
        return t.trim()
    }

    fun parseTimestamp(rawToken: String?): Long {
        if (rawToken == null) return -1L
        var token = rawToken.trim()
        val spaceIdx = token.indexOf(' ')
        if (spaceIdx > 0) token = token.substring(0, spaceIdx).trim()
        token = token.replace(',', '.')
        val parts = token.split(":")
        return try {
            when (parts.size) {
                3 -> {
                    val h = parts[0].trim().toLong()
                    val m = parts[1].trim().toLong()
                    val s = parts[2].trim().toDouble()
                    ((h * 3600 + m * 60 + s) * 1000).toLong()
                }
                2 -> {
                    val m = parts[0].trim().toLong()
                    val s = parts[1].trim().toDouble()
                    ((m * 60 + s) * 1000).toLong()
                }
                else -> -1L
            }
        } catch (_: Throwable) {
            -1L
        }
    }

    fun mergeOverlappingCues(cues: List<SubtitleCue>): List<SubtitleCue> {
        if (cues.size <= 1) return cues
        val sorted = cues.sortedWith(compareBy<SubtitleCue> { it.startMs }.thenBy { it.endMs })
        val merged = ArrayList<SubtitleCue>(sorted.size)
        for (c in sorted) {
            if (c.text.isEmpty()) continue
            val last = merged.lastOrNull()
            if (last != null && kotlin.math.abs(c.startMs - last.startMs) <= 50 &&
                kotlin.math.abs(c.endMs - last.endMs) <= 50
            ) {
                if (!last.text.contains(c.text)) {
                    last.text = "${last.text}\n${c.text}"
                }
                continue
            }
            merged.add(SubtitleCue(c.startMs, c.endMs, c.text))
        }
        return merged
    }
}
