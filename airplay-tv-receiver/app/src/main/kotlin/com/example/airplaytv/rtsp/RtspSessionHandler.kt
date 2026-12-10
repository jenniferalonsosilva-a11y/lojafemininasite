package com.example.airplaytv.rtsp

import android.util.Log
import com.example.airplaytv.StreamController
import com.example.airplaytv.rtp.RtpPacket
import com.example.airplaytv.rtp.RtpUdpReceiver
import com.example.airplaytv.sdp.Sdp
import java.io.BufferedInputStream
import java.net.DatagramSocket

/**
 * Maquina de estados RTSP de uma conexao.
 * Metodos suportados: OPTIONS, ANNOUNCE, SETUP, RECORD, SET_PARAMETER,
 * GET_PARAMETER, FLUSH, PAUSE, TEARDOWN.
 */
class RtspSessionHandler(
    private val controller: StreamController,
    private val tag: String
) : AutoCloseable {

    private val sessionId: String = (100000..999999).random().toString()
    private var sdp: Sdp? = null
    private var mediaKind: MediaKind = MediaKind.UNKNOWN
    private var pendingInterleaved: Int? = null        // canal RTP (TCP interleaved)
    private var udpReceivers: List<RtpUdpReceiver> = emptyList()
    private var recording = false

    private enum class MediaKind { UNKNOWN, VIDEO, AUDIO }

    // ------------------------------------------------------------------ requests
    fun onRequest(req: LineRequest, input: BufferedInputStream): Reply =
        when (req.method.uppercase()) {

            "OPTIONS" -> Reply("200 OK", headers = mapOf("Public" to PUBLIC_METHODS))

            "ANNOUNCE" -> onAnnounce(req)

            "SETUP" -> onSetup(req)

            "RECORD" -> {
                startReceivers()
                recording = true
                controller.setStatus("Recebendo stream (${mediaKind})")
                Reply(
                    "200 OK",
                    headers = linkedMapOf(
                        "Session" to "$sessionId;timeout=60",
                        "Audio-Jack-Status" to "connected; type=digital"
                    )
                )
            }

            "SET_PARAMETER" -> onSetParameter(req)

            "GET_PARAMETER" -> Reply(
                "200 OK",
                headers = mapOf("Session" to sessionId),
                contentType = "text/parameters",
                body = "volume: 0.000000\r\n".toByteArray()
            )

            "FLUSH" -> {
                udpReceivers.forEach { it.flush() }
                controller.flushVideo()
                Reply("200 OK", headers = mapOf("Session" to sessionId))
            }

            "PAUSE" -> Reply("200 OK", headers = mapOf("Session" to sessionId))

            "TEARDOWN" -> {
                controller.stopStream()
                close()
                Reply("200 OK", headers = mapOf("Session" to sessionId))
            }

            else -> Reply("455 Method Not Allowed", headers = mapOf("Public" to PUBLIC_METHODS))
        }

    // ------------------------------------------------------------------ ANNOUNCE
    private fun onAnnounce(req: LineRequest): Reply {
        val parsed = Sdp.parse(String(req.body, Charsets.UTF_8))
        sdp = parsed
        mediaKind = when {
            parsed.video != null -> MediaKind.VIDEO
            parsed.audio != null -> MediaKind.AUDIO
            else -> MediaKind.UNKNOWN
        }
        Log.i(tag, "ANNOUNCE: media=$mediaKind mids=${parsed.medias.map { it.type }}")
        when (mediaKind) {
            MediaKind.VIDEO -> parsed.video?.let { controller.onVideoSdp(it) }
            MediaKind.AUDIO -> parsed.audio?.let { controller.onAudioSdp(it) }
            MediaKind.UNKNOWN -> {}
        }
        return Reply("200 OK", headers = mapOf("Session" to sessionId))
    }

    // ------------------------------------------------------------------ SETUP
    private fun onSetup(req: LineRequest): Reply {
        val transport = req.header("transport") ?: ""
        val interleave = Regex("""interleaved=(\d+)-(\d+)""").find(transport)
        val clientPort = Regex("""client_port=(\d+)-(\d+)""").find(transport)
        val headers = linkedMapOf("Session" to "$sessionId;timeout=60")

        when {
            transport.contains("TCP", ignoreCase = true) || interleave != null -> {
                val c0 = interleave?.groupValues?.get(1) ?: "0"
                val c1 = interleave?.groupValues?.get(2) ?: "1"
                pendingInterleaved = c0.toInt()
                headers["Transport"] = "RTP/AVP/TCP;unicast;interleaved=$c0-$c1;mode=record"
                Log.i(tag, "SETUP interleaved canal $c0-$c1")
            }

            clientPort != null -> {
                val cp = clientPort.groupValues[1]
                val cr = clientPort.groupValues[2]
                val rtp = DatagramSocket(0)
                val rtcp = DatagramSocket(0)
                val control = DatagramSocket(0)
                val timing = DatagramSocket(0)
                headers["Transport"] = buildString {
                    append("RTP/AVP/UDP;unicast;mode=record")
                    append(";client_port=$cp-$cr")
                    append(";server_port=${rtp.localPort}-${rtcp.localPort}")
                    append(";control_port=${control.localPort}")
                    append(";timing_port=${timing.localPort}")
                }
                val kind = mediaKind
                val rtpReceiver = RtpUdpReceiver(rtp, "rtp-$kind", RtpUdpReceiver.Mode.RTP) { pkt ->
                    route(kind, pkt)
                }
                // timing_port: le RTCP SR e responde RR (mantem lip-sync AirTunes)
                val timingReceiver = RtpUdpReceiver(timing, "timing", RtpUdpReceiver.Mode.TIMING)
                // RTCP companion + control_port: apenas drenados
                val discards = listOf(rtcp to "rtcp", control to "control").map { (s, n) ->
                    RtpUdpReceiver(s, n, RtpUdpReceiver.Mode.DISCARD)
                }
                udpReceivers = listOf(rtpReceiver, timingReceiver) + discards
                Log.i(tag, "SETUP UDP rtp=${rtp.localPort} client=$cp/$cr")
            }

            else -> {
                // Cliente nao declarou porta -> assume interleaved no proprio socket RTSP
                pendingInterleaved = 0
                headers["Transport"] = "RTP/AVP/TCP;unicast;interleaved=0-1;mode=record"
                Log.i(tag, "SETUP sem Transport declarado -> interleaved 0-1")
            }
        }
        return Reply("200 OK", headers = headers)
    }

    private fun startReceivers() {
        if (pendingInterleaved == null) udpReceivers.forEach { it.start() }
        // interleaved: os frames chegam em onInterleaved() pelo socket RTSP
    }

    // ------------------------------------------------------------------ parametros
    private fun onSetParameter(req: LineRequest): Reply {
        val ct = req.header("content-type") ?: ""
        if (ct.startsWith("text/parameters")) {
            val text = String(req.body, Charsets.UTF_8)
            for (line in text.lines()) {
                val k = line.substringBefore(':').trim()
                val v = line.substringAfter(':', "").trim()
                when (k) {
                    "volume" -> v.toFloatOrNull()?.let { controller.setVolumeDb(it) }
                    "progress" -> Log.d(tag, "progress $v")
                }
            }
        } else {
            // artwork ("image"), metadata -> recebido e ignorado nesta versao
            Log.d(tag, "SET_PARAMETER binario: ${req.body.size} bytes ($ct)")
        }
        return Reply("200 OK", headers = mapOf("Session" to sessionId))
    }

    // ------------------------------------------------------------------ stream
    /**
     * Chamado pelo AirPlayServer a cada quadro "$ ch len" lido do socket RTSP.
     * O frame interleaved contem o PACOTE RTP COMPLETO (cabecalho + payload),
     * entao o parse RTP acontece aqui - igual ao caminho UDP.
     */
    fun onInterleaved(channel: Int, frame: ByteArray) {
        if (!recording) return
        if (channel % 2 != 0) return                       // canal impar = RTCP
        val pkt = RtpPacket.parse(frame, frame.size)
        if (pkt == null) {
            Log.w(tag, "frame interleaved invalido (${frame.size} bytes)")
            return
        }
        route(mediaKind, pkt)
    }

    private fun route(kind: MediaKind, pkt: RtpPacket) {
        when (kind) {
            MediaKind.VIDEO -> controller.onVideoPacket(pkt)
            MediaKind.AUDIO -> controller.onAudioPacket(pkt)
            MediaKind.UNKNOWN -> {}
        }
    }

    override fun close() {
        recording = false
        udpReceivers.forEach { it.close() }
        udpReceivers = emptyList()
        pendingInterleaved = null
    }

    private companion object {
        const val PUBLIC_METHODS =
            "OPTIONS, ANNOUNCE, SETUP, RECORD, PAUSE, FLUSH, TEARDOWN, SET_PARAMETER, GET_PARAMETER"
    }
}
