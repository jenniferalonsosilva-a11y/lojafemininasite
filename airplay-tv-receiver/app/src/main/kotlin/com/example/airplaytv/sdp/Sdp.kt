package com.example.airplaytv.sdp

import android.util.Base64

/** Parser de SDP (corpo do ANNOUNCE) - extrai rtpmap, fmtp e sprop-parameter-sets. */
data class Sdp(val medias: List<Media>) {

    data class Media(
        val type: String,                      // "video" | "audio"
        val payloadTypes: List<Int>,
        /** pt -> "H264/90000", "mpeg4-generic/44100/2", "AppleLossless/44100/2" */
        val rtpmap: Map<Int, String>,
        /** pt -> params do fmtp (packetization-mode, sprop-parameter-sets, config...) */
        val fmtp: Map<Int, Map<String, String>>,
        val framerate: Double?
    ) {
        val primaryPt: Int get() = payloadTypes.firstOrNull() ?: 96
        val encoding: String
            get() = rtpmap[primaryPt]?.substringBefore('/')?.lowercase() ?: ""

        /** SPS/PPS vindos do SDP (quando existem; senao usamos os in-band). */
        fun spropParameterSets(): Pair<ByteArray?, ByteArray?> {
            val sprop = fmtp[primaryPt]?.get("sprop-parameter-sets") ?: return null to null
            val parts = sprop.split(',')
            val sps = parts.getOrNull(0)
                ?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() }
            val pps = parts.getOrNull(1)
                ?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() }
            return sps to pps
        }

        fun packetizationMode(): Int =
            fmtp[primaryPt]?.get("packetization-mode")?.toIntOrNull() ?: 0
    }

    val video: Media? get() = medias.firstOrNull { it.type == "video" }
    val audio: Media? get() = medias.firstOrNull { it.type == "audio" }

    companion object {
        fun parse(text: String): Sdp {
            val medias = ArrayList<Media>()
            var cur: Media? = null
            var curPts = ArrayList<Int>()
            val curRtpmap = HashMap<Int, String>()
            val curFmtp = HashMap<Int, Map<String, String>>()
            var curFps: Double? = null

            // Copia os maps para a Media antes de limpar (haveria vazamento entre
            // m=video e m=audio se fosse referencia compartilhada).
            fun flush() {
                cur?.let {
                    medias += it.copy(
                        payloadTypes = curPts.toList(),
                        rtpmap = curRtpmap.toMap(),
                        fmtp = curFmtp.toMap(),
                        framerate = curFps
                    )
                }
            }

            for (raw in text.split("\n")) {
                val line = raw.trim { it == '\r' || it == ' ' || it == '\n' }
                when {
                    line.startsWith("m=") -> {
                        flush()
                        curPts = ArrayList()
                        curRtpmap.clear()
                        curFmtp.clear()
                        curFps = null
                        val toks = line.substring(2).split(" ")
                        cur = Media(
                            type = toks.firstOrNull() ?: "unknown",
                            payloadTypes = emptyList(),
                            rtpmap = emptyMap(), fmtp = emptyMap(), framerate = null
                        )
                        curPts += toks.drop(3).mapNotNull { it.toIntOrNull() }
                    }

                    line.startsWith("a=rtpmap:") && cur != null -> {
                        // a=rtpmap:96 H264/90000
                        val v = line.substringAfter("a=rtpmap:")
                        val pt = v.substringBefore(' ').toIntOrNull() ?: continue
                        curRtpmap[pt] = v.substringAfter(' ').trim()
                    }

                    line.startsWith("a=fmtp:") && cur != null -> {
                        // a=fmtp:96 packetization-mode=1;sprop-parameter-sets=Z0..,aM..
                        val v = line.substringAfter("a=fmtp:")
                        val pt = v.substringBefore(' ').toIntOrNull() ?: continue
                        val params = v.substringAfter(' ').split(';').mapNotNull {
                            val i = it.indexOf('=')
                            if (i > 0) it.substring(0, i).trim() to it.substring(i + 1).trim()
                            else null
                        }.toMap()
                        curFmtp[pt] = (curFmtp[pt] ?: emptyMap()) + params
                    }

                    line.startsWith("a=framerate:") && cur != null ->
                        curFps = line.substringAfter(':').trim().toDoubleOrNull()
                }
            }
            flush()
            return Sdp(medias)
        }
    }
}
