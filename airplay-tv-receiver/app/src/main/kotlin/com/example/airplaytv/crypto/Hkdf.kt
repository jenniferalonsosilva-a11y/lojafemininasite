package com.example.airplaytv.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * HKDF-SHA512 (RFC 5869) exatamente como usado pelo HAP/AirPlay 2:
 *   HKDF-SHA512(secret, salt = "<string ASCII>", info = "<string ASCII>", 32)
 * Strings de referencia (shairport pair_ap / airplay-cli):
 *   Pair-Verify-Encrypt-Salt / Pair-Verify-Encrypt-Info
 *   Control-Salt / Control-Write-Encryption-Key / Control-Read-Encryption-Key
 */
object Hkdf {

    fun sha512(secret: ByteArray, salt: String, info: String, outLen: Int = 32): ByteArray {
        val mac = Mac.getInstance("HmacSHA512")

        // extract
        mac.init(SecretKeySpec(salt.toByteArray(Charsets.US_ASCII), "HmacSHA512"))
        val prk = mac.doFinal(secret)

        // expand
        mac.init(SecretKeySpec(prk, "HmacSHA512"))
        val infoBytes = info.toByteArray(Charsets.US_ASCII)
        val out = ArrayList<Byte>(outLen)
        var t = ByteArray(0)
        var counter = 1
        while (out.size < outLen) {
            mac.reset()
            mac.update(t)
            mac.update(infoBytes)
            mac.update(byteArrayOf(counter.toByte()))
            t = mac.doFinal()
            out.addAll(t.toList())
            counter++
        }
        return out.copyOf(outLen)
    }
}
