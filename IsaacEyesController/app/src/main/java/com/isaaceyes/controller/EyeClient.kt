package com.isaaceyes.controller

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors

object EyeClient {
    const val UDP_PORT = 8766
    const val DEFAULT_HTTP_PORT = 8765
    const val BEACON_PREFIX = "ISAAC_EYES"

    data class Host(val ip: String, val port: Int)

    private val io = Executors.newCachedThreadPool()

    fun discover(
        timeoutMs: Int = 4000,
        onFound: (Host) -> Unit,
        onDone: () -> Unit,
    ) {
        io.execute {
            val seen = HashSet<String>()
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    soTimeout = 800
                    bind(InetSocketAddress(UDP_PORT))
                }
                val buf = ByteArray(512)
                val deadline = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < deadline) {
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        val text = String(packet.data, 0, packet.length, StandardCharsets.UTF_8).trim()
                        if (!text.startsWith(BEACON_PREFIX)) continue
                        val parts = text.split(";")
                        // ISAAC_EYES;v1;8765;192.168.x.x
                        val port = parts.getOrNull(2)?.toIntOrNull() ?: DEFAULT_HTTP_PORT
                        val ip = parts.getOrNull(3)?.takeIf { it.isNotBlank() && it != "0.0.0.0" }
                            ?: packet.address.hostAddress
                            ?: continue
                        val key = "$ip:$port"
                        if (seen.add(key)) {
                            onFound(Host(ip, port))
                        }
                    } catch (_: Exception) {
                        /* timeout slice */
                    }
                }
            } catch (_: Exception) {
                /* bind failed — user can type IP */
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

    fun setColor(host: Host, color: String, onResult: (ok: Boolean, detail: String) -> Unit) {
        io.execute {
            try {
                val url = URL("http://${host.ip}:${host.port}/color?name=${java.net.URLEncoder.encode(color, "UTF-8")}")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 2500
                    readTimeout = 2500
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

    fun ping(host: Host, onResult: (ok: Boolean) -> Unit) {
        io.execute {
            try {
                val url = URL("http://${host.ip}:${host.port}/ping")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 2000
                    readTimeout = 2000
                    requestMethod = "GET"
                }
                val ok = conn.responseCode in 200..299
                conn.disconnect()
                onResult(ok)
            } catch (_: Exception) {
                onResult(false)
            }
        }
    }
}
