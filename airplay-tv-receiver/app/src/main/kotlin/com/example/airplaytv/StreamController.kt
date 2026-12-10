package com.example.airplaytv

import android.util.Log
import android.view.Surface
import com.example.airplaytv.media.AudioPipeline
import com.example.airplaytv.media.VideoPipeline
import com.example.airplaytv.rtp.RtpPacket
import com.example.airplaytv.sdp.Sdp

/**
 * Ponte entre as sessoes RTSP e os pipelines de midia. Thread-safe.
 * Recebe pacotes RTP completos (UDP ou TCP interleaved) e os distribui por midia.
 */
class StreamController {

    private val video = VideoPipeline { setStatus("video: $it") }
    private val audio = AudioPipeline { setStatus("audio: $it") }

    @Volatile
    var onStatus: (String) -> Unit = {}

    fun attachSurface(surface: Surface?) = video.attachSurface(surface)

    fun setStatus(text: String) {
        Log.i(TAG, text)
        onStatus(text)
    }

    fun onVideoSdp(media: Sdp.Media) = video.onSdp(media)
    fun onAudioSdp(media: Sdp.Media) = audio.onSdp(media)

    /** Pacote RTP de video ja parseado (caminhos UDP e interleaved). */
    fun onVideoPacket(pkt: RtpPacket) = video.onPayload(pkt.payload)

    /** Pacote RTP de audio: seq real da rede, essencial a reordenação correta. */
    fun onAudioPacket(pkt: RtpPacket) = audio.onPayload(seq = pkt.seq, payload = pkt.payload)

    fun setVolumeDb(db: Float) {
        Log.d(TAG, "volume ${db}dB")
    }

    fun flushVideo() = video.flush()

    fun stopStream() {
        setStatus("stream encerrado")
        video.stop()
        audio.stop()
    }

    fun release() = stopStream()

    private companion object {
        const val TAG = "StreamController"
    }
}
