package id.shisen.app.data.network

import java.io.FilterOutputStream
import java.io.OutputStream

object TlsDesyncHelper {
    private const val SPLIT_OFFSET = 2
    private const val SPLIT_DELAY_MS = 30L

    fun wrapOutputStream(out: OutputStream): OutputStream = object : FilterOutputStream(out) {
        private var firstHandshakeSplit = false

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (!firstHandshakeSplit && len > 5 && b[off].toInt() == 0x16) {
                firstHandshakeSplit = true
                val firstPart = (5 + SPLIT_OFFSET).coerceAtMost(len - 1)
                if (firstPart in 6 until len) {
                    val recLen = ((b[off + 3].toInt() and 0xFF) shl 8) or (b[off + 4].toInt() and 0xFF)
                    val part1DataLen = firstPart - 5
                    val part2DataLen = (len - firstPart).coerceAtMost((recLen - part1DataLen).coerceAtLeast(0))
                    if (part1DataLen > 0 && part2DataLen > 0 && firstPart + part2DataLen == len) {
                        val rec1 = ByteArray(5 + part1DataLen)
                        rec1[0] = b[off]
                        rec1[1] = b[off + 1]
                        rec1[2] = b[off + 2]
                        rec1[3] = ((part1DataLen shr 8) and 0xFF).toByte()
                        rec1[4] = (part1DataLen and 0xFF).toByte()
                        System.arraycopy(b, off + 5, rec1, 5, part1DataLen)

                        val rec2 = ByteArray(5 + part2DataLen)
                        rec2[0] = b[off]
                        rec2[1] = b[off + 1]
                        rec2[2] = b[off + 2]
                        rec2[3] = ((part2DataLen shr 8) and 0xFF).toByte()
                        rec2[4] = (part2DataLen and 0xFF).toByte()
                        System.arraycopy(b, off + firstPart, rec2, 5, part2DataLen)

                        out.write(rec1)
                        out.flush()
                        try {
                            Thread.sleep(SPLIT_DELAY_MS)
                        } catch (_: InterruptedException) {
                        }
                        out.write(rec2)
                        out.flush()
                        return
                    }
                }
            }
            out.write(b, off, len)
        }

        override fun write(b: Int) {
            out.write(b)
        }
    }
}
