package com.valkyrie.companion

import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Minimal single-file HTTP host for fetch-exec payloads: serves one body at every path on a chosen
 * port, on the phone's LAN. Authorised engagement use. HTTP only, no TLS. Start/stop from the UI.
 *
 * Each connection is handled on its own short-lived daemon thread with a read timeout, so a silent
 * client cannot wedge the accept loop and [stop] stays reliable. Sockets are closed on every path.
 */
class PayloadServer {
    @Volatile private var socket: ServerSocket? = null
    @Volatile var running: Boolean = false
        private set
    private val hitCount = AtomicInteger(0)
    val hits: Int get() = hitCount.get()

    fun start(port: Int, body: String, onHit: (() -> Unit)? = null): Boolean {
        if (running) return true
        return try {
            val s = ServerSocket(port)
            socket = s; running = true; hitCount.set(0)
            val payload = body.toByteArray()
            val header = (
                "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\n" +
                    "Content-Length: ${payload.size}\r\nConnection: close\r\n\r\n"
                ).toByteArray()
            thread(isDaemon = true, name = "payload-http") {
                while (running) {
                    try {
                        val c = s.accept()
                        thread(isDaemon = true) { serve(c, header, payload, onHit) }
                    } catch (_: Exception) {
                        // socket closed by stop()
                    }
                }
            }
            true
        } catch (_: Exception) {
            running = false; socket = null; false
        }
    }

    private fun serve(c: Socket, header: ByteArray, payload: ByteArray, onHit: (() -> Unit)?) {
        try {
            c.soTimeout = READ_TIMEOUT
            // drain the request line(s) so the client doesn't RST; a stalled client times out
            runCatching {
                val input = c.getInputStream()
                var prev = -1
                var count = 0
                while (count < 8192) {
                    val b = input.read()
                    if (b == -1) break
                    if (prev == '\r'.code && b == '\n'.code) break // first CRLF = end of request line
                    prev = b; count++
                }
            }
            c.getOutputStream().apply { write(header); write(payload); flush() }
            hitCount.incrementAndGet()
            onHit?.invoke()
        } catch (_: Exception) {
            // bad/slow client — drop it
        } finally {
            runCatching { c.close() }
        }
    }

    fun stop() {
        running = false
        runCatching { socket?.close() }
        socket = null
    }

    private companion object {
        const val READ_TIMEOUT = 10000
    }
}
