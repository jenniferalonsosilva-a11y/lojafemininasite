package com.example.airplaytv.media

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.util.Log
import android.view.Surface
import com.example.airplaytv.rtp.H264Depacketizer
import com.example.airplaytv.sdp.Sdp
import java.nio.ByteBuffer
import java.util.ArrayDeque

/**
 * Une tudo: SDP -> csd/SPS -> decoder; RTP payload -> depacketizer -> NAL -> decoder.
 * Suporta SPS/PPS vindos do SDP (sprop) OU in-band (chegando no meio do stream),
 * e reconfigura o codec se a resolucao mudar durante o espelhamento.
 */
class VideoPipeline(private val onStatus: (String) -> Unit) {

    private val lock = Any()
    private var surface: Surface? = null
    private var decoder: VideoDecoder? = null
    private var sps: ByteArray? = null
    private var pps: ByteArray? = null
    private var configuredSize: SpsParser.Size? = null
    private val preStart = ArrayDeque<ByteArray>()    // NALs antes do decoder existir
    private val depacketizer = H264Depacketizer { nal -> handleNal(nal) }
    private var lastStatus = ""

    // ------------------------------------------------------------------ surface
    fun attachSurface(s: Surface?) {
        synchronized(lock) {
            surface = s
            if (s == null) stopDecoder() else maybeStartLocked()
        }
    }

    // ------------------------------------------------------------------ SDP
    fun onSdp(media: Sdp.Media) {
        synchronized(lock) {
            val (s, p) = media.spropParameterSets()
            if (s != null) sps = s
            if (p != null) pps = p
            sps?.let { SpsParser.parse(it) }?.let { configuredSize = it }
            status(
                "video ${media.encoding} pt=${media.primaryPt} " +
                        "pkt-mode=${media.packetizationMode()} size=${configuredSize ?: "in-band"}"
            )
            maybeStartLocked()
        }
    }

    // ------------------------------------------------------------------ RTP
    fun onPayload(payload: ByteArray) = depacketizer.onPayload(payload)

    private fun handleNal(nal: ByteArray) {
        synchronized(lock) {
            when (nal[0].toInt() and 0x1F) {

                7 -> {                                      // SPS
                    sps = nal
                    val size = SpsParser.parse(nal)
                    if (size != null && size != configuredSize && decoder != null) {
                        configuredSize = size
                        status("resolucao mudou para ${size.width}x${size.height} -> reconfigurar")
                        restartLocked()
                        return
                    }
                    if (size != null) configuredSize = size
                    maybeStartLocked()
                    return
                }

                8 -> {                                      // PPS
                    pps = nal
                    maybeStartLocked()
                    return
                }
            }

            val d = decoder
            if (d != null) {
                d.feed(nal)
            } else {
                if (preStart.size >= 64) preStart.removeFirst()
                preStart.addLast(nal)                       // aguarda surface/SPS
            }
        }
    }

    // ------------------------------------------------------------------ lifecycle
    private fun maybeStartLocked() {
        if (decoder != null) return
        val s = surface ?: return
        val size = configuredSize ?: return                 // precisa de dimensoes conhecidas

        val format = MediaFormat.createVideoFormat(
            MediaFormat.MIMETYPE_VIDEO_AVC, size.width, size.height
        )
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 4 * 1024 * 1024)
        format.setInteger(MediaFormat.KEY_OPERATING_RATE, 120)
        format.setInteger(MediaFormat.KEY_PRIORITY, 0)      // tempo real
        if (Build.VERSION.SDK_INT >= 31) {
            format.setBoolean(MediaFormat.KEY_LOW_LATENCY, true)  // sem B-frames/DPB cheio
        }
        sps?.let { format.setByteBuffer("csd-0", ByteBuffer.wrap(startCode(it))) }
        pps?.let { format.setByteBuffer("csd-1", ByteBuffer.wrap(startCode(it))) }

        try {
            decoder = VideoDecoder(
                surface = s,
                onFormat = { f ->
                    val w = f.getInteger(MediaFormat.KEY_WIDTH)
                    val h = f.getInteger(MediaFormat.KEY_HEIGHT)
                    status("decodificando ${w}x$h")
                },
                onError = { e -> status("erro codec: $e") }
            ).also { it.configure(format) }
        } catch (t: Throwable) {
            Log.e(TAG, "falha ao configurar codec", t)
            status("falha no codec: ${t.message}")
            decoder = null
            return
        }
        while (preStart.isNotEmpty()) decoder?.feed(preStart.removeFirst())
    }

    private fun restartLocked() {
        stopDecoder()
        preStart.clear()
        maybeStartLocked()
    }

    private fun stopDecoder() {
        decoder?.stop()
        decoder = null
    }

    fun stop() {
        synchronized(lock) {
            stopDecoder()
            preStart.clear()
            depacketizer.reset()
            sps = null
            pps = null
            configuredSize = null
        }
    }

    fun flush() {
        synchronized(lock) { depacketizer.reset() }
    }

    private fun status(s: String) {
        if (s != lastStatus) {
            lastStatus = s
            onStatus(s)
        }
    }

    private fun startCode(nal: ByteArray) = byteArrayOf(0, 0, 0, 1) + nal

    private companion object {
        const val TAG = "VideoPipeline"
    }
}
