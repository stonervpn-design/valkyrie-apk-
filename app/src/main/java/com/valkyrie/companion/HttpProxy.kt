package com.valkyrie.companion

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * A forward HTTP proxy for authorised traffic inspection. Point a device's proxy at this phone's
 * LAN IP + port. Plain HTTP requests are logged (method + host + path) and forwarded; HTTPS
 * (`CONNECT`) is tunnelled blind — host logged, body opaque (no TLS interception without a CA).
 */
class HttpProxy {
    @Volatile private var socket: ServerSocket? = null
    @Volatile var running: Boolean = false
        private set

    fun start(port: Int, onLog: (String) -> Unit): Boolean {
        if (running) return true
        return try {
            val s = ServerSocket(port); socket = s; running = true
            thread(isDaemon = true, name = "mitm-proxy") {
                while (running) {
                    try {
                        val client = s.accept()
                        thread(isDaemon = true) { handle(client, onLog) }
                    } catch (_: Exception) { /* closed by stop() */ }
                }
            }
            true
        } catch (_: Exception) { running = false; socket = null; false }
    }

    fun stop() {
        running = false
        runCatching { socket?.close() }
        socket = null
    }

    private fun handle(client: Socket, onLog: (String) -> Unit) {
        runCatching {
            val cin = client.getInputStream()
            val reader = BufferedReader(InputStreamReader(cin))
            val requestLine = reader.readLine() ?: return
            val headerLines = mutableListOf<String>()
            var l = reader.readLine()
            while (!l.isNullOrEmpty()) { headerLines.add(l); l = reader.readLine() }
            val req = MitmParser.parse(requestLine) ?: run { client.close(); return }

            if (req.isConnect) {
                val (h, p) = MitmParser.splitHostPort(req.hostPort, 443)
                onLog("CONNECT $h:$p (tunnelled)")
                val upstream = Socket(h, p)
                client.getOutputStream().apply { write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray()); flush() }
                pump(client, upstream)
            } else {
                val (h, p) = MitmParser.splitHostPort(req.hostPort, 80)
                onLog("${req.method} http://${req.hostPort}${req.path}")
                val upstream = Socket(h, p)
                val out = upstream.getOutputStream()
                out.write("${req.method} ${req.path} HTTP/1.1\r\n".toByteArray())
                headerLines.forEach { out.write("$it\r\n".toByteArray()) }
                out.write("Connection: close\r\n\r\n".toByteArray()); out.flush()
                // relay body (if any) then the response
                upstream.getInputStream().copyTo(client.getOutputStream())
                client.close(); upstream.close()
            }
        }
        runCatching { client.close() }
    }

    /** Bidirectional blind tunnel for CONNECT. */
    private fun pump(a: Socket, b: Socket) {
        val t = thread(isDaemon = true) { runCatching { a.getInputStream().copyTo(b.getOutputStream()) }; runCatching { b.close() } }
        runCatching { b.getInputStream().copyTo(a.getOutputStream()) }
        runCatching { a.close() }
        t.join(1000)
    }
}
