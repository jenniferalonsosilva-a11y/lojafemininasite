package com.example.airplaytv.rtsp

import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * Mensagem generica de linha-based: RTSP e HTTP tem a mesma forma de head
 * ("VERBURI versao\\r\\n headers \\r\\n\\r\\n body"), por isso um parser unico.
 */
data class LineRequest(
    val method: String,     // "RTSP/1.0" (1a linha RTSP) ou "GET" (1a linha HTTP)
    val uri: String,        // "/info"  ou "rtsp://host/x"
    val version: String,    // "1.0"    ou "HTTP/1.1"
    val headers: Map<String, String>,   // chaves em minusculas
    val body: ByteArray
) {
    val isRtsp: Boolean get() = method.startsWith("RTSP")
    fun header(name: String): String? = headers[name.lowercase()]
    val cseq: String get() = header("cseq") ?: "0"
}

sealed class WireMessage {
    data class Request(val request: LineRequest) : WireMessage()
    data class Interleaved(val channel: Int, val payload: ByteArray) : WireMessage()
}

object RtspReader {

    /** Le o proximo quadro do socket: frame interleaved ("$ ch len") ou uma requisicao. */
    fun read(input: BufferedInputStream): WireMessage? {
        input.mark(4)
        val b = input.read()
        if (b < 0) return null

        if (b == '$'.code) {                 // RTP/RTCP sobre o proprio TCP (AirPlay usa muito)
            val ch = input.read()
            val l1 = input.read()
            val l2 = input.read()
            if (ch < 0 || l1 < 0 || l2 < 0) return null
            val len = (l1 shl 8) or l2
            val payload = ByteArray(len)
            if (!readFully(input, payload)) return null
            return WireMessage.Interleaved(ch, payload)
        }

        input.reset()
        val requestLine = readLine(input) ?: return null
        val parts = requestLine.split(" ")
        if (parts.size < 3) return null

        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: return null
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) {
                headers[line.substring(0, idx).trim().lowercase()] =
                    line.substring(idx + 1).trim()
            }
        }
        val len = headers["content-length"]?.toIntOrNull() ?: 0
        val body = ByteArray(len)
        if (len > 0 && !readFully(input, body)) return null

        return WireMessage.Request(
            LineRequest(
                method = parts[0], uri = parts[1], version = parts[2],
                headers = headers, body = body
            )
        )
    }

    private fun readLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) break
            if (c != '\r'.code) sb.append(c.toChar())
        }
        return sb.toString()
    }

    private fun readFully(input: InputStream, dest: ByteArray): Boolean {
        var off = 0
        while (off < dest.size) {
            val n = input.read(dest, off, dest.size - off)
            if (n < 0) return false
            off += n
        }
        return true
    }
}

/** Resposta servida tanto para HTTP quanto para RTSP (troca-se apenas a linha de status). */
data class Reply(
    val okLine: String,                       // "200 OK" / "455 Method Not Allowed"
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray = ByteArray(0),
    val contentType: String? = null
) {
    /** Serializa a resposta completa (status + headers + corpo). */
    fun buildBytes(isRtsp: Boolean, cseq: String): ByteArray {
        val proto = if (isRtsp) "RTSP/1.0" else "HTTP/1.1"
        val sb = StringBuilder()
        sb.append("$proto $okLine\r\n")
        sb.append("CSeq: ").append(cseq).append("\r\n")
        sb.append("Server: AirPlayTV/0.1\r\n")
        contentType?.let { sb.append("Content-Type: ").append(it).append("\r\n") }
        if (body.isNotEmpty()) sb.append("Content-Length: ").append(body.size).append("\r\n")
        for ((k, v) in headers) sb.append(k).append(": ").append(v).append("\r\n")
        sb.append("\r\n")
        val head = sb.toString().toByteArray(Charsets.ISO_8859_1)
        return if (body.isEmpty()) head else head + body
    }

    fun writeTo(out: OutputStream, isRtsp: Boolean, cseq: String) {
        out.write(buildBytes(isRtsp, cseq))
        out.flush()
    }
}
