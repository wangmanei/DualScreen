package com.dualscreen.service

import com.dualscreen.Constants
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList

class StreamServer {

    private var serverSocket: ServerSocket? = null
    private val clients = CopyOnWriteArrayList<Socket>()
    private var isRunning = false
    private var acceptThread: Thread? = null

    fun start() {
        isRunning = true
        acceptThread = Thread {
            try {
                serverSocket = ServerSocket(Constants.PORT)
                while (isRunning) {
                    try {
                        val socket = serverSocket?.accept() ?: continue
                        clients.add(socket)
                    } catch (_: Exception) { break }
                }
            } catch (_: Exception) {}
        }.apply { start() }
    }

    fun broadcast(data: ByteArray) {
        val iterator = clients.iterator()
        while (iterator.hasNext()) {
            val socket = iterator.next()
            try {
                if (socket.isConnected && !socket.isClosed) {
                    val sizePrefix = ByteArray(4).apply {
                        this[0] = (data.size shr 24).toByte()
                        this[1] = (data.size shr 16).toByte()
                        this[2] = (data.size shr 8).toByte()
                        this[3] = data.size.toByte()
                    }
                    val os: OutputStream = socket.getOutputStream()
                    synchronized(os) {
                        os.write(sizePrefix)
                        os.write(data)
                        os.flush()
                    }
                }
            } catch (_: Exception) {
                try { socket.close() } catch (_: Exception) {}
                clients.remove(socket)
            }
        }
    }

    fun getClientCount(): Int = clients.size

    fun stop() {
        isRunning = false
        try { serverSocket?.close() } catch (_: Exception) {}
        for (s in clients) { try { s.close() } catch (_: Exception) {} }
        clients.clear()
        try { acceptThread?.join(2000) } catch (_: InterruptedException) {}
    }
}
