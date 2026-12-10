package com.example.airplaytv.media

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.CodecProfileLevel
import android.media.MediaCodec
import android.media.MediaFormat
import android.util.Log
import com.example.airplaytv.sdp.Sdp

/**
 * Audio do AirPlay/mirroring em mpeg4-generic (AAC-LC).
 *
 * ATENCAO: se o SDP indicar AppleLossless (ALAC) ou AAC-ELD fora do padrao,
 * o decode e recusado aqui e vira roadmap (ffmpeg-kit / libavcodec), enquanto
 * isso anuncie no TXT _raop apenas codecs que voce de fato decodifica.
 */
class AudioPipeline(private val onStatus: (String) -> Unit) {

    private var codec: MediaCodec? = null
    private var track: AudioTrack? = null
    private var sampleRate = 44100
    private var channels = 2
    private var active = false
    private var codecOk = true
    private val reorder = HashMap<Int, ByteArray>()
    private var expectedSeq = -1
    private var sdpEncoding = ""

    fun onSdp(media: Sdp.Media) {
        sdpEncoding = media.encoding
        val rtpmap = media.rtpmap[media.primaryPt] ?: ""
        // formato: mpeg4-generic/44100/2
        rtpmap.substringAfter('/', "").split('/').forEachIndexed { i, v ->
            when (i) {
                0 -> v.toIntOrNull()?.let { sampleRate = it }
                1 -> v.toIntOrNull()?.let { channels = it }
            }
        }
        if (sdpEncoding.contains("alac") || sdpEncoding.contains("eld")) {
            codecOk = false
            onStatus("audio $sdpEncoding: decode nao implementado (roadmap)")
            return
        }
        try {
            startCodec(media.fmtp[media.primaryPt]?.get("config"))
        } catch (t: Throwable) {
            codecOk = false
            onStatus("audio indisponivel: ${t.message}")
        }
    }

    private fun startCodec(configHex: String?) {
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels
        )
        format.setInteger(MediaFormat.KEY_AAC_PROFILE, CodecProfileLevel.AACObjectLC)
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        if (configHex != null) {
            format.setByteBuffer("csd-0", java.nio.ByteBuffer.wrap(hexToBytes(configHex)))
        }
        codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
            configure(format, null, null, 0)
            start()
        }

        val channelMask =
            if (channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
        track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_AAC_LC)
                    .setSampleRate(sampleRate)
                    .setChannelMask(channelMask)
                    .build()
            )
            .setBufferSizeInBytes(sampleRate * channels * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        track?.play()
        active = true
        onStatus("audio AAC $sampleRate/$channels ativo")
    }

    /** Chamado com o payload RTP do fluxo de audio (seq usado para reordenacao). */
    fun onPayload(seq: Int, payload: ByteArray) {
        if (!active || !codecOk) return
        if (expectedSeq < 0) expectedSeq = seq
        reorder[seq] = payload
        while (true) {
            val frame = reorder.remove(expectedSeq) ?: break
            deliverAu(frame)
            expectedSeq = (expectedSeq + 1) and 0xFFFF
        }
        if (reorder.size > 32) {
            reorder.clear()
            expectedSeq = seq
        }
    }

    private fun deliverAu(frame: ByteArray) {
        // mpeg4-generic: 2 bytes AU-headers-length (em bits) + AU headers de 16 bits
        if (frame.size < 4) return
        val hdrBits = ((frame[0].toInt() and 0xFF) shl 8) or (frame[1].toInt() and 0xFF)
        val hdrBytes = (hdrBits + 7) / 8
        val offset = 2 + hdrBytes
        if (offset >= frame.size) return

        val c = codec ?: return
        try {
            val inIdx = c.dequeueInputBuffer(10_000)
            if (inIdx < 0) return
            val inBuf = c.getInputBuffer(inIdx) ?: return
            inBuf.clear()
            inBuf.put(frame, offset, frame.size - offset)
            c.queueInputBuffer(inIdx, 0, frame.size - offset, 0, 0)

            val info = MediaCodec.BufferInfo()
            val outIdx = c.dequeueOutputBuffer(info, 10_000)
            if (outIdx >= 0) {
                val outBuf = c.getOutputBuffer(outIdx)
                if (outBuf != null && info.size > 0) {
                    outBuf.position(info.offset)
                    outBuf.limit(info.offset + info.size)
                    track?.write(outBuf, info.size, AudioTrack.WRITE_BLOCKING)
                }
                c.releaseOutputBuffer(outIdx, false)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "audio: ${t.message}")
        }
    }

    fun stop() {
        active = false
        try {
            codec?.stop(); codec?.release()
        } catch (_: Throwable) {
        }
        try {
            track?.stop(); track?.release()
        } catch (_: Throwable) {
        }
        codec = null
        track = null
        reorder.clear()
        expectedSeq = -1
    }

    private fun hexToBytes(h: String): ByteArray {
        val clean = h.replace(" ", "")
        return ByteArray(clean.length / 2) {
            clean.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }
    }

    private companion object {
        const val TAG = "AudioPipeline"
    }
}
