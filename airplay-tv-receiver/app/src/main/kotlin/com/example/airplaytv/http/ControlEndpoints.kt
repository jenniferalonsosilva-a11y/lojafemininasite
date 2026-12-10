package com.example.airplaytv.http

import android.util.Log
import com.example.airplaytv.config.AirPlayConfig
import com.example.airplaytv.discovery.DeviceIdentity
import com.example.airplaytv.net.PlistXml
import com.example.airplaytv.pairing.PairingManager
import com.example.airplaytv.rtsp.LineRequest
import com.example.airplaytv.rtsp.Reply

/**
 * Endpoints HTTP do AirPlay (porta 7000), conforme o trafego observado em
 * receptores open-source (UxPlay/RPiPlay) e em capturas de um iPhone real.
 */
class ControlEndpoints(
    private val identity: DeviceIdentity,
    private val pairing: PairingManager,
    private val onStatus: (String) -> Unit = {}
) {

    fun handle(req: LineRequest): Reply {
        val path = req.uri.substringBefore('?')
        Log.d(TAG, "${req.method} $path")
        return when {
            path == "/info" || path == "/server-info" -> info()

            path == "/playback-info" -> playbackInfo()

            path == "/pair-verify" -> pairVerify(req)

            path == "/pair-setup" ->
                notImplemented("pair-setup (SRP-6a SHA-512, PIN 3939/transiente) - ver README")

            path == "/fp-setup" ->
                notImplemented("FairPlay DRM - ver README/roadmap")

            path == "/reverse" -> Reply("200 OK")   // canal de eventos reverso: stub

            path == "/play" || path == "/stop" || path == "/scrub" ||
                path == "/rate" || path == "/volume" -> {
                onStatus("Playback HTTP: $path")
                Reply("200 OK")
            }

            path == "/getProperty" || path == "/setProperty" ->
                Reply("404 Not Found", contentType = "text/plain")

            else -> Reply("404 Not Found", contentType = "text/plain")
        }
    }

    /** HAP pair-verify: M1 -> M2 -> M3 -> M4 (corpo em TLV8, octet-stream). */
    private fun pairVerify(req: LineRequest): Reply {
        val resp = pairing.handleVerify(req.body)
            ?: return notImplemented("pair-verify: mensagem sem state esperado (corpo: ${req.body.size} B)")
        return Reply(
            "200 OK",
            contentType = "application/octet-stream",
            body = resp
        )
    }

    /** Resposta obrigatoria: sem ela o iPhone nem tenta o RTSP. */
    private fun info() = Reply(
        "200 OK",
        contentType = "text/x-apple-plist+xml",
        body = PlistXml.document(
            linkedMapOf(
                "deviceid" to identity.deviceId,
                "features" to AirPlayConfig.AIRPLAY_FEATURES,
                "model" to AirPlayConfig.MODEL,
                "srcvers" to AirPlayConfig.SRC_VERS,
                "pk" to identity.publicKey,          // data de 32 bytes
                "vv" to AirPlayConfig.PROTO_VERS,
                "flags" to 4,
                "keepAliveLowInterval" to 1.5,
                "keepAliveHighInterval" to 20.0
            )
        )
    )

    private fun playbackInfo() = Reply(
        "200 OK",
        contentType = "text/x-apple-plist+xml",
        body = PlistXml.document(
            linkedMapOf(
                "readyToPlay" to true,
                "playbackBufferEmpty" to false,
                "rate" to 1.0,
                "duration" to 0.0,
                "position" to 0.0
            )
        )
    )

    private fun notImplemented(what: String): Reply {
        Log.w(TAG, "501 nao implementado: $what")
        return Reply(
            "501 Not Implemented",
            contentType = "text/plain",
            body = "TODO: $what".toByteArray()
        )
    }

    private companion object {
        const val TAG = "ControlHttp"
    }
}
