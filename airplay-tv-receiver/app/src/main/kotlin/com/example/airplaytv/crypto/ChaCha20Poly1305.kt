package com.example.airplaytv.crypto

import java.math.BigInteger

/**
 * ChaCha20-Poly1305 (RFC 8439) em Kotlin puro, sem depender de providers
 * (nem todo Android/BC expoe "ChaCha20-Poly1305" via JCE).
 *
 * Uso do AirPlay 2 / HAP:
 *  - nonce = 4 bytes zerados + rotulo ASCII ("PV-Msg02", "PV-Msg03");
 *  - AAD   = campo de tamanho do frame (quando ha framing do canal).
 */
object ChaCha20Poly1305 {

    private const val TAG_SIZE = 16

    /** @return ciphertext (mesmo tamanho do texto) + tag de 16 bytes. */
    fun encrypt(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray {
        require(key.size == 32 && nonce.size == 12) { "key=32, nonce=12" }
        val polyKey = chacha20Block(key, nonce, 0).copyOf(32)
        val ct = chacha20Xor(key, nonce, 1, plaintext)
        val tag = poly1305(polyKey, aad, ct)
        return ct + tag
    }

    /** @return texto claro ou null se a tag de autenticacao falhar. */
    fun decrypt(key: ByteArray, nonce: ByteArray, data: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray? {
        require(key.size == 32 && nonce.size == 12) { "key=32, nonce=12" }
        if (data.size < TAG_SIZE) return null
        val ct = data.copyOf(data.size - TAG_SIZE)
        val tag = data.copyOfRange(data.size - TAG_SIZE, data.size)
        val polyKey = chacha20Block(key, nonce, 0).copyOf(32)
        val expected = poly1305(polyKey, aad, ct)
        // comparacao em tempo constante
        var diff = 0
        for (i in 0 until TAG_SIZE) diff = diff or (tag[i].toInt() xor expected[i].toInt())
        if (diff != 0) return null
        return chacha20Xor(key, nonce, 1, ct)
    }

    /** Nonce HAP: 4 bytes zerados + rotulo de 8 bytes (ex.: "PV-Msg02"). */
    fun hapNonce(label: String): ByteArray {
        val n = ByteArray(12)
        label.toByteArray(Charsets.US_ASCII).copyInto(n, 4)
        return n
    }

    // ------------------------------------------------------------------ ChaCha20

    private fun chacha20Xor(key: ByteArray, nonce: ByteArray, startCounter: Int, input: ByteArray): ByteArray {
        val out = ByteArray(input.size)
        var counter = startCounter
        var off = 0
        while (off < input.size) {
            val block = chacha20Block(key, nonce, counter)
            val n = minOf(64, input.size - off)
            for (i in 0 until n) out[off + i] = (input[off + i].toInt() xor block[i].toInt()).toByte()
            off += n
            counter++
        }
        return out
    }

    private fun chacha20Block(key: ByteArray, nonce: ByteArray, counter: Int): ByteArray {
        val s = IntArray(16)
        s[0] = 0x61707865; s[1] = 0x3320646e; s[2] = 0x79622d32; s[3] = 0x6b206574
        for (i in 0 until 8) s[4 + i] = le32(key, i * 4)
        s[12] = counter
        for (i in 0 until 3) s[13 + i] = le32(nonce, i * 4)

        val w = s.copyOf()
        repeat(10) {                       // 20 rounds = 10 "double rounds"
            // colunas
            qr(w, 0, 4, 8, 12); qr(w, 1, 5, 9, 13); qr(w, 2, 6, 10, 14); qr(w, 3, 7, 11, 15)
            // diagonais
            qr(w, 0, 5, 10, 15); qr(w, 1, 6, 11, 12); qr(w, 2, 7, 8, 13); qr(w, 3, 4, 9, 14)
        }
        val out = ByteArray(64)
        for (i in 0 until 16) {
            val v = w[i] + s[i]
            out[i * 4] = v.toByte()
            out[i * 4 + 1] = (v ushr 8).toByte()
            out[i * 4 + 2] = (v ushr 16).toByte()
            out[i * 4 + 3] = (v ushr 24).toByte()
        }
        return out
    }

    private fun qr(w: IntArray, a: Int, b: Int, c: Int, d: Int) {
        w[a] += w[b]; w[d] = rotl(w[d] xor w[a], 16)
        w[c] += w[d]; w[b] = rotl(w[b] xor w[c], 12)
        w[a] += w[b]; w[d] = rotl(w[d] xor w[a], 8)
        w[c] += w[d]; w[b] = rotl(w[b] xor w[c], 7)
    }

    private fun rotl(v: Int, n: Int) = (v shl n) or (v ushr (32 - n))

    private fun le32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)

    // ------------------------------------------------------------------ Poly1305

    private val P = BigInteger.ONE.shiftLeft(130).subtract(BigInteger.valueOf(5))
    private val MASK128 = BigInteger.ONE.shiftLeft(128).subtract(BigInteger.ONE)

    private fun poly1305(polyKey: ByteArray, aad: ByteArray, ct: ByteArray): ByteArray {
        // r clamped (conforme donna: palavras 0..=0x0fffffff, 1..3 & 0xfffffffc)
        val rBytes = polyKey.copyOf(16)
        rBytes[3] = (rBytes[3].toInt() and 0x0F).toByte()
        rBytes[7] = (rBytes[7].toInt() and 0xFC).toByte()
        rBytes[11] = (rBytes[11].toInt() and 0xFC).toByte()
        rBytes[15] = (rBytes[15].toInt() and 0xFC).toByte()
        val r = le(rBytes)
        val s = le(polyKey.copyOfRange(16, 32))
        val acc = BigInteger.ZERO

        var a = acc
        fun absorb(buf: ByteArray) {
            var off = 0
            while (off < buf.size) {
                val n = minOf(16, buf.size - off)
                val block = ByteArray(n)
                buf.copyInto(block, 0, off, off + n)
                val v = le(block).add(BigInteger.ONE.shiftLeft(128))   // marcador +2^128
                a = a.add(v).multiply(r).mod(P)
                off += n
            }
        }
        absorb(aad)
        absorb(ct)
        val tag = a.add(s).and(MASK128)
        return leEncode(tag, 16)
    }

    private fun le(b: ByteArray): BigInteger = BigInteger(1, b.reversedArray())  // little-endian

    private fun leEncode(v: BigInteger, size: Int): ByteArray {
        val bytes = v.toByteArray().reversedArray()          // agora little-endian
        val out = ByteArray(size)
        bytes.copyInto(out, 0, 0, minOf(bytes.size, size))
        return out
    }
}
