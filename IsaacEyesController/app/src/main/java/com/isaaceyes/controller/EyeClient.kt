package com.isaaceyes.controller

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

object EyeClient {
    const val BEACON_PORT = 8766
    const val DEFAULT_HTTP_PORT = 8765
    const val DEFAULT_LOOK_PORT = 8767
    const val BEACON_PREFIX = "ISAAC_EYES"

    data class Host(
        val ip: String,
        val port: Int = DEFAULT_HTTP_PORT,
        val lookPort: Int = DEFAULT_LOOK_PORT,
    )

    private val cmdIo = Executors.newSingleThreadExecutor()
    private val netIo = Executors.newCachedThreadPool()
    private val lookSocket = AtomicReference<DatagramSocket?>(null)
    private val lookTarget = AtomicReference<InetSocketAddress?>(null)

    fun bindHost(host: Host) {
        lookTarget.set(InetSocketAddress(InetAddress.getByName(host.ip), host.lookPort))
        ensureLookSocket()
    }

    fun clearHost() {
        lookTarget.set(null)
    }

    private fun ensureLookSocket(): DatagramSocket {
        lookSocket.get()?.let { return it }
        synchronized(this) {
            lookSocket.get()?.let { return it }
            val sock = DatagramSocket()
            sock.broadcast = false
            lookSocket.set(sock)
            return sock
        }
    }

    /** Fire-and-forget UDP look — no TCP handshake. */
    fun setLook(host: Host, x: Float, y: Float) {
        try {
            bindHost(host)
            val addr = lookTarget.get() ?: return
            val payload = "LOOK;$x;$y".toByteArray(StandardCharsets.UTF_8)
            ensureLookSocket().send(DatagramPacket(payload, payload.size, addr))
        } catch (_: Exception) {
            /* drop packet if wifi blips */
        }
    }

    fun discover(
        timeoutMs: Int = 5000,
        onFound: (Host) -> Unit,
        onDone: () -> Unit,
    ) {
        netIo.execute {
            val seen = HashSet<String>()
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    soTimeout = 700
                    bind(InetSocketAddress(BEACON_PORT))
                }
                val buf = ByteArray(512)
                val deadline = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < deadline) {
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        parseBeacon(packet)?.let { host ->
                            val key = "${host.ip}:${host.port}"
                            if (seen.add(key)) onFound(host)
                        }
                    } catch (_: Exception) {
                        /* timeout slice */
                    }
                }
            } catch (_: Exception) {
                /* bind failed */
            } finally {
                try {
                    socket?.close()
                } catch (_: Exception) {
                    /* ignore */
                }
                onDone()
            }
        }
    }

    /** Keep listening for beacons; useful to refresh link without blocking UI. */
    fun listenBeacons(
        running: () -> Boolean,
        onFound: (Host) -> Unit,
    ) {
        netIo.execute {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    soTimeout = 1200
                    bind(InetSocketAddress(BEACON_PORT))
                }
                val buf = ByteArray(512)
                while (running()) {
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        parseBeacon(packet)?.let(onFound)
                    } catch (_: Exception) {
                        /* timeout */
                    }
                }
            } catch (_: Exception) {
                /* ignore */
            } finally {
                try {
                    socket?.close()
                } catch (_: Exception) {
                    /* ignore */
                }
            }
        }
    }

    private fun parseBeacon(packet: DatagramPacket): Host? {
        val text = String(packet.data, 0, packet.length, StandardCharsets.UTF_8).trim()
        if (!text.startsWith(BEACON_PREFIX)) return null
        val parts = text.split(";")
        val port = parts.getOrNull(2)?.toIntOrNull() ?: DEFAULT_HTTP_PORT
        val ip = parts.getOrNull(3)?.takeIf { it.isNotBlank() && it != "0.0.0.0" }
            ?: packet.address.hostAddress
            ?: return null
        val look = parts.getOrNull(4)?.toIntOrNull() ?: DEFAULT_LOOK_PORT
        return Host(ip, port, look)
    }

    fun get(host: Host, path: String, onResult: (ok: Boolean, detail: String) -> Unit) {
        cmdIo.execute {
            try {
                val url = URL("http://${host.ip}:${host.port}$path")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 2000
                    readTimeout = 2000
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                }
                val code = conn.responseCode
                val body = try {
                    conn.inputStream.bufferedReader().readText()
                } catch (_: Exception) {
                    conn.errorStream?.bufferedReader()?.readText().orEmpty()
                }
                conn.disconnect()
                onResult(code in 200..299 && body.contains("\"ok\":true"), body.ifBlank { "HTTP $code" })
            } catch (e: Exception) {
                onResult(false, e.message ?: "failed")
            }
        }
    }

    fun setColor(host: Host, color: String, onResult: (ok: Boolean, detail: String) -> Unit) {
        get(host, "/color?name=${enc(color)}", onResult)
    }

    fun setSplit(host: Host, left: String, right: String, onResult: (ok: Boolean, detail: String) -> Unit) {
        get(host, "/color?left=${enc(left)}&right=${enc(right)}", onResult)
    }

    fun setPulse(host: Host, on: Boolean, onResult: (ok: Boolean, detail: String) -> Unit) {
        get(host, "/pulse?on=${if (on) 1 else 0}", onResult)
    }

    fun stop(host: Host, onResult: (ok: Boolean, detail: String) -> Unit) {
        get(host, "/stop", onResult)
    }

    fun ping(host: Host, onResult: (ok: Boolean) -> Unit) {
        get(host, "/ping") { ok, _ -> onResult(ok) }
    }

    private fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")
}
