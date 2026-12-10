package com.example.airplaytv.rtp

import android.util.Log
import java.io.Closeable
import java.net.DatagramPacket
import java.net.DatagramSocket

/**
 * Loop de leitura UDP de um fluxo.
 *
 * Modos:
 *  - RTP:        parseia pacotes e entrega [RtpPacket] ao pipeline (video/audio);
 *  - TIMING:     le RTCP Sender Report e responde Receiver Report (lip-sync AirTunes);
 *  - DISCARD:    apenas drena (RTCP companion do server_port, control_port).
 */
class RtpUdpReceiver(
    private val socket: DatagramSocket,
    private val name: String,
    private val mode: Mode = Mode.DISCARD,
    private val onPacket: (RtpPacket) -> Unit = {}
) : Closeable {

    enum class Mode { RTP, TIMING, DISCARD }

    @Volatile
    private var running = false
    private var thread: Thread? = null
    private var count = 0
    private val ourSsrc: Int = Rtcp.newSsrc()

    fun start() {
        if (running) return
        running = true
        thread = Thread({
            val buf = ByteArray(64 * 1024)
            while (running) {
                val packet = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(packet)
                } catch (_: Throwable) {
                    break
                }
                count++
                val len = packet.length
                val receivedAt = System.nanoTime()
                when (mode) {
                    Mode.DISCARD -> Unit

                    Mode.TIMING -> handleRtcp(buf, len, packet, receivedAt)

                    Mode.RTP -> {
                        val pkt = RtpPacket.parse(buf, len) ?: continue
                        onPacket(pkt)
                    }
                }
            }
            Log.i(name, "encerrado apos $count pacotes")
        }, name).apply {
            isDaemon = true
            start()
        }
    }

    private fun handleRtcp(
        buf: ByteArray,
        len: Int,
        packet: DatagramPacket,
        receivedAt: Long
    ) {
        if (!Rtcp.isSenderReport(buf, len)) return
        val rr = Rtcp.buildReceiverReport(buf.copyOf(len), receivedAt, System.nanoTime(), ourSsrc)
            ?: return
        try {
            // ecoa para o mesmo endereco/porta de onde veio o SR (timing_port do cliente)
            socket.send(DatagramPacket(rr, rr.size, packet.address, packet.port))
        } catch (t: Throwable) {
            Log.w(name, "falha ao enviar RTCP RR: ${t.message}")
        }
    }

    /** FLUSH do RTSP: zera contadores; o reset real do depacketizador e do pipeline. */
    fun flush() {
        count = 0
    }

    override fun close() {
        running = false
        try {
            socket.close()
        } catch (_: Throwable) {
        }
    }
}
