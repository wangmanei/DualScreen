package com.dualscreen.network

import java.io.InputStream
import java.net.Socket

class StreamClient(
    private val host: String,
    private val port: Int,
    private val onFrame: (ByteArray) -> Unit,
    private val onConnected: () -> Unit,
    private val onDisconnected: () -> Unit
) {
    private var socket: Socket? = null
    private var isRunning = false
    private var thread: Thread? = null

    fun connect() {
        isRunning = true
        thread = Thread {
            try {
                socket = Socket(host, port).apply { soTimeout = 30000 }
                onConnected()
                val input: InputStream = socket!!.getInputStream()
                val sizeBuf = ByteArray(4)
                while (isRunning) {
                    try {
                        var read = 0
                        while (read < 4) { val n = input.read(sizeBuf, read, 4 - read); if (n == -1) throw Exception(); read += n }
                        val len = ((sizeBuf[0].toInt() and 0xFF) shl 24) or ((sizeBuf[1].toInt() and 0xFF) shl 16) or ((sizeBuf[2].toInt() and 0xFF) shl 8) or (sizeBuf[3].toInt() and 0xFF)
                        if (len in 1..4_000_000) {
                            val frame = ByteArray(len); var total = 0
                            while (total < len) { val n = input.read(frame, total, len - total); if (n == -1) throw Exception(); total += n }
                            onFrame(frame)
                        }
                    } catch (_: Exception) { if (isRunning) onDisconnected(); break }
                }
            } catch (_: Exception) { if (isRunning) onDisconnected() }
        }.apply { start() }
    }

    fun disconnect() {
        isRunning = false
        try { socket?.close() } catch (_: Exception) {}
        try { thread?.join(2000) } catch (_: InterruptedException) {}
        socket = null; thread = null
    }
}
