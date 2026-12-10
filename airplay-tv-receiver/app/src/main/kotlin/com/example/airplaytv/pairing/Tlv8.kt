package com.example.airplaytv.pairing

/**
 * Codec TLV8 (HomeKit/AirPlay 2): [tipo:1][tamanho:1][valor...] com fragmentacao
 * em blocos de 255 bytes para valores maiores.
 *
 * Tags usadas em /pair-setup e /pair-verify (numeracao HAP, confirmada em
 * shairport-sync pair_ap e airplay-cli ap2_hap.c):
 */
object Tlv8 {
    const val METHOD = 0x00.toByte()
    const val IDENTIFIER = 0x01.toByte()
    const val SALT = 0x02.toByte()
    const val PUBLIC_KEY = 0x03.toByte()
    const val PROOF = 0x04.toByte()
    const val ENCRYPTED = 0x05.toByte()
    const val STATE = 0x06.toByte()
    const val ERROR = 0x07.toByte()
    const val SIGNATURE = 0x0A.toByte()
    const val FLAGS = 0x13.toByte()

    /** Constroi bytes TLV, fragmentando valores > 255 (chaves SRP tem 384). */
    fun encode(vararg entries: Pair<Byte, ByteArray>): ByteArray {
        val out = ArrayList<Byte>(64)
        for ((tag, value) in entries) {
            if (value.isEmpty()) {
                out.add(tag); out.add(0)
                continue
            }
            var off = 0
            while (off < value.size) {
                val n = minOf(255, value.size - off)
                out.add(tag)
                out.add(n.toByte())
                for (i in 0 until n) out.add(value[off + i])
                off += n
            }
        }
        return out.toByteArray()
    }

    /** Decodifica e CONCATENA fragmentos do mesmo tipo (ex.: public key SRP). */
    fun decode(data: ByteArray): Map<Byte, ByteArray> {
        val map = LinkedHashMap<Byte, ArrayList<Byte>>()
        var pos = 0
        while (pos + 2 <= data.size) {
            val tag = data[pos]
            val len = data[pos + 1].toInt() and 0xFF
            pos += 2
            if (pos + len > data.size) break
            val list = map.getOrPut(tag) { ArrayList() }
            for (i in 0 until len) list.add(data[pos + i])
            pos += len
        }
        return map.mapValues { (_, v) -> v.toByteArray() }
    }

    fun stateOf(tlv: Map<Byte, ByteArray>): Int =
        tlv[STATE]?.firstOrNull()?.toInt() ?: -1

    fun encodeState(state: Int, vararg rest: Pair<Byte, ByteArray>): ByteArray =
        encode(*(arrayOf(STATE to byteArrayOf(state.toByte())) + rest))
}
