package com.example.airplaytv.rtp

/**
 * RTP payload H.264 (RFC 6184) -> NAL units completos com start code Annex-B.
 * Suporta: NAL unico (1..23), STAP-A (24) e FU-A (28) - o usado pelo iOS.
 */
class H264Depacketizer(private val emit: (ByteArray) -> Unit) {

    private var fuBuffer: ByteArray? = null

    fun onPayload(payload: ByteArray) {
        if (payload.isEmpty()) return
        val nalType = payload[0].toInt() and 0x1F
        when {

            nalType in 1..23 -> {                       // NAL unit completo
                emit(payload)
            }

            nalType == 24 -> {                          // STAP-A: agregacao de NALs
                var p = 1
                while (p + 2 <= payload.size) {
                    val nlen = ((payload[p].toInt() and 0xFF) shl 8) or
                        (payload[p + 1].toInt() and 0xFF)
                    p += 2
                    if (p + nlen > payload.size) break
                    emit(payload.copyOfRange(p, p + nlen))
                    p += nlen
                }
            }

            nalType == 28 -> {                          // FU-A: fragmentacao
                if (payload.size < 3) return
                val hdr = payload[0].toInt() and 0xFF
                val fu = payload[1].toInt() and 0xFF
                val start = (fu and 0x80) != 0
                val end = (fu and 0x40) != 0
                val unitType = fu and 0x1F
                val nri = hdr and 0x60                  // preserva o NRI original
                val chunk = payload.copyOfRange(2, payload.size)

                if (start) {
                    val rebuilt = ByteArray(1 + chunk.size)
                    rebuilt[0] = (nri or unitType).toByte()
                    System.arraycopy(chunk, 0, rebuilt, 1, chunk.size)
                    fuBuffer = rebuilt
                } else {
                    val buf = fuBuffer ?: return
                    fuBuffer = buf + chunk
                }
                if (end) {
                    fuBuffer?.let(emit)
                    fuBuffer = null
                }
            }

            // 25/26 (STAP-B/MTAP) e 0/29/30 nao sao usados pelo AirPlay - descartar
        }
    }

    fun reset() {
        fuBuffer = null
    }
}
