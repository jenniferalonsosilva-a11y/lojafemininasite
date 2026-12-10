package com.example.airplaytv.media

/** Extrai dimensoes do SPS (H.264) para configurar o MediaCodec com o tamanho real. */
object SpsParser {

    data class Size(val width: Int, val height: Int)

    fun parse(sps: ByteArray): Size? = try {
        if (sps.size < 4 || (sps[0].toInt() and 0x1F) != 7) null
        else {
            val r = BitReader(sps, 1)
            val profileIdc = r.u(8)
            r.u(8)                                  // constraint flags + reserved
            r.u(8)                                  // level_idc
            r.ue()                                  // seq_parameter_set_id

            var chroma = 1
            if (profileIdc in intArrayOf(
                    100, 110, 122, 244, 44, 83, 86, 118, 128, 138, 139, 134, 135
                )
            ) {
                chroma = r.ue()
                if (chroma == 3) r.u(1)
                r.ue(); r.ue(); r.u(1)              // bit depths, qpprime bypass
                if (r.u(1) == 1) {                  // seq_scaling_matrix_present
                    val n = if (chroma != 3) 8 else 12
                    for (i in 0 until n) {
                        if (r.u(1) == 1) skipScalingList(r, if (i < 6) 16 else 64)
                    }
                }
            }

            r.ue()                                  // log2_max_frame_num_minus4
            when (r.ue()) {                          // pic_order_cnt_type
                0 -> r.ue()
                1 -> {
                    r.u(1); r.se(); r.se()
                    repeat(r.ue()) { r.se() }
                }
            }
            r.ue(); r.u(1)                          // max_num_ref_frames, gaps

            val mbsW = r.ue() + 1
            val mbsH = r.ue() + 1
            val frameMbsOnly = r.u(1)
            if (frameMbsOnly == 0) r.u(1)           // mb_adaptive_frame_field
            r.u(1)                                  // direct_8x8_inference

            var width = mbsW * 16
            var height = (2 - frameMbsOnly) * mbsH * 16
            if (r.u(1) == 1) {                      // frame_cropping
                val l = r.ue(); val t = r.ue(); val rr = r.ue(); val b = r.ue()
                val subW = if (chroma == 0) 1 else 2
                val subH = when (chroma) { 0 -> 1; 1 -> 2; else -> 1 }
                width -= (l + rr) * subW
                height -= (t + b) * subH * (2 - frameMbsOnly)
            }
            Size(width and -2, height and -2)
        }
    } catch (_: Throwable) {
        null
    }

    private fun skipScalingList(r: BitReader, size: Int) {
        var last = 8
        var next = 8
        repeat(size) {
            if (next != 0) next = (last + r.se() + 256) % 256
            last = if (next == 0) last else next
        }
    }

    private class BitReader(private val d: ByteArray, startByte: Int) {
        private var pos = startByte * 8

        private fun bit(): Int {
            val byte = d[pos / 8].toInt() and 0xFF
            val b = (byte shr (7 - (pos % 8))) and 1
            pos++
            return b
        }

        fun u(n: Int): Int {
            var v = 0
            repeat(n) { v = (v shl 1) or bit() }
            return v
        }

        fun ue(): Int {
            var z = 0
            while (bit() == 0) {
                z++
                if (z > 31) error("exp-golomb overflow")
            }
            return ((1 shl z) - 1) + u(z)
        }

        fun se(): Int {
            val v = ue()
            return if (v and 1 == 1) (v + 1) / 2 else -(v / 2)
        }
    }
}
