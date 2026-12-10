package com.example.airplaytv.media

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.util.Log
import android.view.Surface
import java.util.ArrayDeque

/**
 * Decodificador H.264 em modo ASSINCRONO (obrigatorio para baixa latencia):
 * nunca bloqueia a thread de rede e renderiza direto no SurfaceView
 * (releaseOutputBuffer(idx, render = true)).
 */
class VideoDecoder(
    private val surface: Surface,
    private val onFormat: (MediaFormat) -> Unit,
    private val onError: (String) -> Unit
) {
    private val lock = Any()
    private val pending = ArrayDeque<ByteArray>()   // NALs aguardando input buffer
    private val freeInputs = ArrayDeque<Int>()      // indices livres devolvidos pelo callback
    private var codec: MediaCodec? = null
    private var ptsUs = 0L
    private var dropped = 0L

    fun configure(format: MediaFormat) {
        val c = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        c.setCallback(callback)                      // setCallback ANTES de configure/start
        var flags = 0
        if (Build.VERSION.SDK_INT >= 30) {
            flags = flags or MediaCodec.CONFIGURE_FLAG_LOW_LATENCY
        }
        c.configure(format, surface, null, flags)
        c.start()
        codec = c
        Log.i(
            TAG, "decodificador iniciado " +
                    "${format.getInteger(MediaFormat.KEY_WIDTH)}x${format.getInteger(MediaFormat.KEY_HEIGHT)}"
        )
    }

    fun feed(nal: ByteArray) {
        synchronized(lock) {
            if (codec == null) return
            if (pending.size >= MAX_PENDING) {
                pending.removeFirst()
                dropped++                              // controle de latencia: descarta o mais antigo
            }
            pending.addLast(nal)
            drainLocked()
        }
    }

    private fun drainLocked() {
        val c = codec ?: return
        while (pending.isNotEmpty() && freeInputs.isNotEmpty()) {
            val idx = freeInputs.removeFirst()
            val data = pending.removeFirst()
            try {
                val buf = c.getInputBuffer(idx)
                if (buf == null) continue
                buf.clear()
                if (data.size > buf.capacity()) {
                    dropped++
                    c.releaseInputBuffer(idx)          // devolve o buffer (senao vaza input)
                    continue
                }
                buf.put(data)
                c.queueInputBuffer(idx, 0, data.size, ptsUs, 0)
                ptsUs += 16_667L                       // 60 fps nominal (drift irrelevante p/ VV)
            } catch (t: Throwable) {
                Log.w(TAG, "queueInputBuffer: ${t.message} (dropped=$dropped)")
                break
            }
        }
    }

    private val callback = object : MediaCodec.Callback() {
        override fun onInputBufferAvailable(c: MediaCodec, index: Int) {
            synchronized(lock) {
                if (codec !== c) return
                freeInputs.addLast(index)
                drainLocked()
            }
        }

        override fun onOutputBufferAvailable(c: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
            try {
                c.releaseOutputBuffer(index, true)     // true = renderiza no Surface
            } catch (_: Throwable) {
            }
        }

        override fun onOutputFormatChanged(c: MediaCodec, format: MediaFormat) {
            onFormat(format)
        }

        override fun onError(c: MediaCodec, e: MediaCodec.CodecException) {
            Log.e(TAG, "codec error: ${e.diagnosticInfo}")
            onError(e.diagnosticInfo)
        }
    }

    fun stop() {
        val c = synchronized(lock) {
            val tmp = codec
            codec = null
            tmp
        } ?: return
        try {
            synchronized(lock) {
                freeInputs.firstOrNull()?.let { idx ->
                    try {
                        c.queueInputBuffer(idx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } catch (_: Throwable) {
                    }
                }
            }
            c.stop()
        } catch (_: Throwable) {
        }
        try {
            c.release()
        } catch (_: Throwable) {
        }
    }

    private companion object {
        const val TAG = "VideoDecoder"
        const val MAX_PENDING = 48    // ~0,8 s @60fps; acima disso descarta (evita drift)
    }
}
