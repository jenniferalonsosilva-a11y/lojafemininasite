package com.example.airplaytv.net

import android.util.Log
import com.example.airplaytv.StreamController
import com.example.airplaytv.config.AirPlayConfig
import com.example.airplaytv.discovery.DeviceIdentity
import com.example.airplaytv.http.ControlEndpoints
import com.example.airplaytv.pairing.FramedInput
import com.example.airplaytv.pairing.FramedOutput
import com.example.airplaytv.pairing.PairingManager
import com.example.airplaytv.rtsp.RtspReader
import com.example.airplaytv.rtsp.RtspSessionHandler
import com.example.airplaytv.rtsp.WireMessage
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Um unico ServerSocket (:7000) atende:
 *  - HTTP (GET /info, /pair-verify, /fp-setup...)        -> ControlEndpoints
 *  - RTSP (OPTIONS/ANNOUNCE/SETUP/RECORD...)             -> RtspSessionHandler
 *  - RTP interleaved ("$ ch") dentro do socket de RTSP   -> RtspSessionHandler
 * O protocolo e detectado pela 1a linha: "RTSP/1.0" vs "GET ... HTTP/1.1".
 *
 * Apos um /pair-verify bem-sucedido NESTA conexao, o canal passa a usar
 * framing HAP (frames ChaCha20-Poly1305) na leitura e na escrita.
 */
class AirPlayServer(
    private val port: Int,
    private val controller: StreamController,
    private val identity: DeviceIdentity
) {
    private val running = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool { r ->
        Thread(r, "airplay-conn").apply { isDaemon = true }
    }
    private var serverSocket: ServerSocket? = null

    /** Compartilhado entre conexoes: verify e operacao de dispositivo. */
    private val pairing = PairingManager(identity) { msg -> Log.i(HAP_TAG, msg) }

    fun start() {
        if (!running.compareAndSet(false, true)) return
        Thread({
            try {
                val ss = ServerSocket(port).also { it.reuseAddress = true }
                serverSocket = ss
                Log.i(TAG, "Ouvindo em 0.0.0.0:$port")
                while (running.get()) {
                    val socket = try {
                        ss.accept()
                    } catch (_: Throwable) {
                        break
                    }
                    executor.execute { handleConnection(socket) }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Servidor parou", t)
            }
        }, "airplay-accept").start()
    }

    fun stop() {
        running.set(false)
        try {
            serverSocket?.close()
        } catch (_: Throwable) {
        }
        serverSocket = null
        executor.shutdownNow()
    }

    private fun handleConnection(socket: Socket) {
        val tag = "conn-${socket.port}"
        var rtsp: RtspSessionHandler? = null
        var verifyDoneHere = false
        try {
            socket.tcpNoDelay = true
            socket.keepAlive = true

            val rawOut: OutputStream = socket.getOutputStream()
            var input: BufferedInputStream = BufferedInputStream(socket.getInputStream())
            var framedOut: FramedOutput? = null
            var http: ControlEndpoints? = null

            while (true) {
                val msg = RtspReader.read(input) ?: break
                when (msg) {

                    is WireMessage.Interleaved -> {
                        val h = rtsp
                        if (h == null) {
                            Log.w(TAG, "$tag: frame interleaved sem sessao RTSP")
                            continue
                        }
                        h.onInterleaved(msg.channel, msg.payload)
                    }

                    is WireMessage.Request -> {
                        val req = msg.request
                        val reply = if (req.isRtsp) {
                            val h = rtsp ?: RtspSessionHandler(controller, tag).also { rtsp = it }
                            h.onRequest(req, input)
                        } else {
                            val h = http ?: ControlEndpoints(identity, pairing).also { http = it }
                            h.handle(req)
                        }

                        // escrita: cru ou dentro de frame HAP
                        val bytes = reply.buildBytes(req.isRtsp, req.cseq)
                        val fo = framedOut
                        if (fo != null) {
                            fo.write(bytes)
                        } else {
                            rawOut.write(bytes)
                            rawOut.flush()
                        }

                        // fim do M4 do pair-verify nesta conexao -> ativa framing
                        val path = req.uri.substringBefore('?')
                        if (!req.isRtsp && path == "/pair-verify" && pairing.verified && !verifyDoneHere) {
                            val rk = pairing.controlReadKey
                            val wk = pairing.controlWriteKey
                            if (rk != null && wk != null) {
                                /*
                                 * Perspectiva das chaves (airplay-cli ap2_hap.c atua como
                                 * cliente): o cliente escreve com "Control-Write" e le com
                                 * "Control-Read"; logo NOS lemos com Write e escrevemos com
                                 * Read. Se o primeiro frame pos-M4 falhar no decrypt
                                 * ("frame HAP invalida"), troque wk/rk abaixo.
                                 */
                                input = BufferedInputStream(FramedInput(input, wk))
                                framedOut = FramedOutput(rawOut, rk)
                                verifyDoneHere = true
                                Log.i(TAG, "$tag: canal de controle HAP ativado")
                            }
                        }

                        if (req.isRtsp && req.method.equals("TEARDOWN", true)) break
                    }
                }
            }
        } catch (t: Throwable) {
            Log.d(TAG, "$tag encerrada: ${t.message}")
        } finally {
            rtsp?.close()
            try {
                socket.close()
            } catch (_: Throwable) {
            }
            Log.d(TAG, "$tag fechada")
        }
    }

    private companion object {
        const val TAG = "AirPlayServer"
        const val HAP_TAG = "HapPairing"
    }
}
