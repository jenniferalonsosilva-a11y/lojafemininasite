package com.example.airplaytv.rtp

class RtpPacket(
    val payloadType: Int,
    val seq: Int,
    val timestamp: Long,
    val ssrc: Int,
    val marker: Boolean,
    val payload: ByteArray
) {
    companion object {
        fun parse(buf: ByteArray, len: Int): RtpPacket? {
            if (len < 12) return null
            val b0 = buf[0].toInt() and 0xFF
            if ((b0 shr 6) != 2) return null                    // versao != 2
            val cc = b0 and 0x0F
            val hasExt = (b0 and 0x10) != 0
            val hasPad = (b0 and 0x20) != 0

            val b1 = buf[1].toInt() and 0xFF
            val pt = b1 and 0x7F
            val marker = (b1 and 0x80) != 0
            val seq = ((buf[2].toInt() and 0xFF) shl 8) or (buf[3].toInt() and 0xFF)
            val ts = ((buf[4].toLong() and 0xFF) shl 24) or
                ((buf[5].toLong() and 0xFF) shl 16) or
                ((buf[6].toLong() and 0xFF) shl 8) or
                (buf[7].toLong() and 0xFF)
            val ssrc = ((buf[8].toInt() and 0xFF) shl 24) or
                ((buf[9].toInt() and 0xFF) shl 16) or
                ((buf[10].toInt() and 0xFF) shl 8) or
                (buf[11].toInt() and 0xFF)

            var off = 12 + cc * 4
            if (off > len) return null
            if (hasExt) {
                if (off + 4 > len) return null
                val extLen = ((buf[off + 2].toInt() and 0xFF) shl 8) or (buf[off + 3].toInt() and 0xFF)
                off += 4 + extLen * 4
                if (off > len) return null
            }
            var end = len
            if (hasPad && len > 0) {
                val pad = buf[len - 1].toInt() and 0xFF
                end = (len - pad).coerceAtLeast(off)
            }
            if (off >= end) return null

            return RtpPacket(pt, seq, ts, ssrc, marker, buf.copyOfRange(off, end))
        }
    }
}
