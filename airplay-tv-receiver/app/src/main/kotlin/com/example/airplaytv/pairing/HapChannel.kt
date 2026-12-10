package com.example.airplaytv.pairing

import com.example.airplaytv.crypto.ChaCha20Poly1305
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Framing do canal de controle HAP (ativo apos o pair-verify):
 *
 *   frame = [u16 LE tamanho_do_texto_claro] [ciphertext (tamanho)] [tag 16 B]
 *   - texto claro por frame: no maximo 1024 bytes
 *   - nonce: 4 bytes zerados + contador u64 little-endian (por direcao)
 *   - AAD:   os 2 bytes de tamanho do frame
 *
 * As chaves vem do PairingManager (Control-Salt + ...-Encryption-Key).
 */
object HapChannel {

    const val MAX_PLAINTEXT = 1024

    fun nonce(counter: Long): ByteArray {
        val n = ByteArray(12)
        for (i in 0 until 8) n[4 + i] = (counter ushr (i * 8)).toByte()
        return n
    }

    fun frameOf(key: ByteArray, counter: Long, plaintext: ByteArray): ByteArray {
        val aad = byteArrayOf(
            (plaintext.size and 0xFF).toByte(),
            (plaintext.size shr 8).toByte()
        )
        return aad + ChaCha20Poly1305.encrypt(key, nonce(counter), plaintext, aad)
    }
}

/** InputStream que decifra frames HAP sob demanda (leitura pos-pair-verify). */
class FramedInput(private val raw: InputStream, private val key: ByteArray) : InputStream() {

    private var buf = ByteArray(0)
    private var pos = 0
    private var counter = 0L

    override fun read(): Int {
        if (!ensure()) return -1
        return buf[pos++].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (!ensure()) return -1
        val n = minOf(len, buf.size - pos)
        buf.copyInto(b, off, pos, pos + n)
        pos += n
        return n
    }

    private fun ensure(): Boolean {
        while (pos >= buf.size) {
            val lo = raw.read()
            if (lo < 0) return false
            val hi = raw.read()
            if (hi < 0) return false
            val size = lo or (hi shl 8)

            val payload = ByteArray(size + 16)
            var off = 0
            while (off < payload.size) {
                val n = raw.read(payload, off, payload.size - off)
                if (n < 0) throw IOException("frame HAP truncada")
                off += n
            }
            val aad = byteArrayOf((size and 0xFF).toByte(), (size shr 8).toByte())
            val plain = ChaCha20Poly1305.decrypt(key, HapChannel.nonce(counter), payload, aad)
                ?: throw IOException("frame HAP invalida (counter=$counter) — chaves divergem; tente alternar READ/WRITE keys")
            counter++
            buf = plain
            pos = 0
        }
        return true
    }
}

/** Escreve bytes como frames HAP (escrita pos-pair-verify). */
class FramedOutput(private val raw: OutputStream, private val key: ByteArray) {

    private var counter = 0L

    @Synchronized
    fun write(bytes: ByteArray) {
        var off = 0
        while (off < bytes.size) {
            val n = minOf(HapChannel.MAX_PLAINTEXT, bytes.size - off)
            val chunk = bytes.copyOfRange(off, off + n)
            val frame = HapChannel.frameOf(key, counter, chunk)
            raw.write(frame)
            raw.flush()
            counter++
            off += n
        }
    }
}
