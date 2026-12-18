package com.valkyrie.companion

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.SocketException
import kotlin.concurrent.thread

/**
 * Minimal single-file HTTP host for fetch-exec payloads: serves one body at every path on a chosen
 * port, on the phone's LAN. Authorised engagement use. HTTP only, no TLS. Start/stop from the UI.
 */
class PayloadServer {
    @Volatile private var socket: ServerSocket? = null
    @Volatile var running: Boolean = false
        private set
    @Volatile var hits: Int = 0
        private set

    fun start(port: Int, body: String, onHit: (() -> Unit)? = null): Boolean {
        if (running) return true
        return try {
            val s = ServerSocket(port)
            socket = s; running = true; hits = 0
            val payload = body.toByteArray()
            val header = (
                "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\n" +
                    "Content-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
                ).toByteArray()
            thread(isDaemon = true, name = "payload-http") {
                while (running) {
                    try {
                        val c = s.accept()
                        // drain the request line(s) so the client doesn't RST
                        runCatching {
                            val r = BufferedReader(InputStreamReader(c.getInputStream()))
                            var line = r.readLine()
                            while (!line.isNullOrEmpty()) line = r.readLine()
                        }
                        c.getOutputStream().apply { write(header); write(payload); flush() }
                        c.close()
                        hits++
                        onHit?.invoke()
                    } catch (_: SocketException) {
                        // socket closed by stop()
                    } catch (_: Exception) {
                        // ignore a single bad client
                    }
                }
            }
            true
        } catch (_: Exception) {
            running = false; socket = null; false
        }
    }

    fun stop() {
        running = false
        runCatching { socket?.close() }
        socket = null
    }
}
