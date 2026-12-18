package com.valkyrie.companion

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * A forward HTTP proxy for authorised traffic inspection. Point a device's proxy at this phone's
 * LAN IP + port. Plain HTTP requests are logged (method + host + path) and forwarded (body included);
 * HTTPS (`CONNECT`) is tunnelled blind — host logged, body opaque (no TLS interception without a CA).
 *
 * Headers are read byte-wise up to the CRLFCRLF terminator (no BufferedReader prefetch), so the
 * tunnel/body bytes that follow are never swallowed. Every socket carries a read timeout so a stalled
 * peer cannot wedge a worker forever, and both sockets are closed on every path.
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
        var upstream: Socket? = null
        try {
            client.soTimeout = READ_TIMEOUT
            val input = client.getInputStream()
            val header = readHeaderBlock(input) ?: return
            val lines = String(header, Charsets.ISO_8859_1).split("\r\n").filter { it.isNotEmpty() }
            if (lines.isEmpty()) return
            val req = MitmParser.parse(lines[0]) ?: return
            val headerLines = lines.drop(1)

            if (req.isConnect) {
                val (h, p) = MitmParser.splitHostPort(req.hostPort, 443)
                onLog("CONNECT $h:$p (tunnelled)")
                upstream = Socket().apply { connect(InetSocketAddress(h, p), CONNECT_TIMEOUT); soTimeout = READ_TIMEOUT }
                client.getOutputStream().apply { write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray()); flush() }
                pump(client, upstream)
            } else {
                val (h, p) = MitmParser.splitHostPort(req.hostPort, 80)
                onLog("${req.method} http://${req.hostPort}${req.path}")
                upstream = Socket().apply { connect(InetSocketAddress(h, p), CONNECT_TIMEOUT); soTimeout = READ_TIMEOUT }
                val out = upstream.getOutputStream()
                out.write("${req.method} ${req.path} HTTP/1.1\r\n".toByteArray())
                MitmParser.stripHopByHop(headerLines).forEach { out.write("$it\r\n".toByteArray()) }
                out.write("Connection: close\r\n\r\n".toByteArray())
                // forward the request body (POST/PUT) before reading the response
                copyN(input, out, MitmParser.contentLength(headerLines))
                out.flush()
                upstream.getInputStream().copyTo(client.getOutputStream())
                client.getOutputStream().flush()
            }
        } catch (_: Exception) {
            // stalled or broken peer — drop the connection
        } finally {
            runCatching { client.close() }
            runCatching { upstream?.close() }
        }
    }

    /** Read bytes until CRLFCRLF; returns the header block without the terminator, or null. */
    private fun readHeaderBlock(input: InputStream): ByteArray? {
        val buf = ByteArrayOutputStream()
        var m = 0 // matches \r \n \r \n
        while (buf.size() < MAX_HEADER) {
            val b = input.read()
            if (b == -1) return if (buf.size() > 0) buf.toByteArray() else null
            buf.write(b)
            m = when {
                (m == 0 || m == 2) && b == '\r'.code -> m + 1
                (m == 1 || m == 3) && b == '\n'.code -> m + 1
                else -> if (b == '\r'.code) 1 else 0
            }
            if (m == 4) {
                val all = buf.toByteArray()
                return all.copyOf(all.size - 4) // strip terminator
            }
        }
        return buf.toByteArray()
    }

    private fun copyN(input: InputStream, out: OutputStream, n: Int) {
        if (n <= 0) return
        val buf = ByteArray(8192)
        var left = n
        while (left > 0) {
            val r = input.read(buf, 0, minOf(buf.size, left))
            if (r == -1) break
            out.write(buf, 0, r); left -= r
        }
    }

    /** Bidirectional blind tunnel for CONNECT. */
    private fun pump(a: Socket, b: Socket) {
        val t = thread(isDaemon = true) { runCatching { a.getInputStream().copyTo(b.getOutputStream()) }; runCatching { b.close() } }
        runCatching { b.getInputStream().copyTo(a.getOutputStream()) }
        runCatching { a.close() }
        t.join(1000)
    }

    private companion object {
        const val READ_TIMEOUT = 15000
        const val CONNECT_TIMEOUT = 8000
        const val MAX_HEADER = 65536
    }
}
