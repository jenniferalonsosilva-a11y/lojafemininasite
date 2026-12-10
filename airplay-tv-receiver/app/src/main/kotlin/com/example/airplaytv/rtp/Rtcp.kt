package com.example.airplaytv.rtp

import java.util.Random

/**
 * RTCP (RFC 3550) minimo para o AirTunes:
 *  - le o Sender Report (PT=200) que o iOS manda no timing_port;
 *  - responde com um Receiver Report (PT=201) contendo LSR/DLSR, para que o
 *    remetente calcule round-trip e mantenha a referencia de tempo de audio.
 * Sem esse RR o stream de audio do AirPlay tende a ser encerrado/desincronizado.
 */
object Rtcp {

    const val PT_SR = 200
    const val PT_RR = 201

    private val random = Random()

    fun payloadType(buf: ByteArray, len: Int): Int =
        if (len >= 2) buf[1].toInt() and 0x7F else -1

    fun isSenderReport(buf: ByteArray, len: Int): Boolean =
        len >= 28 && payloadType(buf, len) == PT_SR

    /**
     * Monta um RR com um unico bloco de relatorio para o SSRC que enviou o SR.
     * @param sr          pacote SR recebido
     * @param receivedAt  nanoTime no momento em que o SR chegou (para DLSR)
     * @param now         nanoTime atual
     */
    fun buildReceiverReport(
        sr: ByteArray,
        receivedAt: Long,
        now: Long,
        ourSsrc: Int
    ): ByteArray? {
        if (sr.size < 28) return null

        // SSRC do remetente do SR (bytes 4..7)
        val sourceSsrc = readU32(sr, 4)
        // NTP 64 bits (bytes 8..15) -> LSR = bits 16..47 (meios 32 bits)
        val ntpSec = readU32(sr, 8)
        val ntpFrac = readU32(sr, 12)
        val lsr = ((ntpSec and 0xFFFF) shl 16) or (ntpFrac ushr 16)
        // DLSR em 1/65536 s
        val elapsedNs = (now - receivedAt).coerceAtLeast(0)
        val dlsr = ((elapsedNs * 65536) / 1_000_000_000L).coerceAtMost(0xFFFF_FFFFL).toInt()

        // RTP timestamp de sequencia mais alta recebida (campo nao e rastreado aqui;
        // 0 e aceitavel em fluxos onde so importa o keepalive de tempo).
        val out = ByteArray(32)
        // header: V=2, P=0, RC=1, PT=201, length=7 (8 words - 1)
        out[0] = 0x81.toByte()
        out[1] = PT_RR.toByte()
        out[2] = 0x00
        out[3] = 0x07
        writeU32(out, 4, ourSsrc)
        writeU32(out, 8, sourceSsrc)
        out[12] = 0                      // fraction lost
        out[13] = 0; out[14] = 0; out[15] = 0  // cumulative lost
        writeU32(out, 16, 0)             // extended highest seq
        writeU32(out, 20, 0)             // interarrival jitter
        writeU32(out, 24, lsr)
        writeU32(out, 28, dlsr)
        return out
    }

    fun newSsrc(): Int = random.nextInt()

    private fun readU32(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun writeU32(b: ByteArray, off: Int, v: Int) {
        b[off] = (v ushr 24).toByte()
        b[off + 1] = (v ushr 16).toByte()
        b[off + 2] = (v ushr 8).toByte()
        b[off + 3] = v.toByte()
    }
}
