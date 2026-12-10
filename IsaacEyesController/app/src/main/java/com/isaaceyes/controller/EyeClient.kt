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
                        val port = parts.getOrNull(2)?.toIntOrNull() ?: DEFAULT_HTTP_PORT
                        val ip = parts.getOrNull(3)?.takeIf { it.isNotBlank() && it != "0.0.0.0" }
                            ?: packet.address.hostAddress
                            ?: continue
                        val key = "$ip:$port"
                        if (seen.add(key)) onFound(Host(ip, port))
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

    fun get(host: Host, path: String, onResult: (ok: Boolean, detail: String) -> Unit) {
        io.execute {
            try {
                val url = URL("http://${host.ip}:${host.port}$path")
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
                onResult(code in 200..299 && (body.contains("\"ok\":true") || path.startsWith("/look")), body.ifBlank { "HTTP $code" })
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

    fun setMood(host: Host, mood: String, onResult: (ok: Boolean, detail: String) -> Unit) {
        get(host, "/mood?name=${enc(mood)}", onResult)
    }

    fun setScene(host: Host, scene: String, onResult: (ok: Boolean, detail: String) -> Unit) {
        get(host, "/scene?name=${enc(scene)}", onResult)
    }

    fun setLook(host: Host, x: Float, y: Float, onResult: (ok: Boolean, detail: String) -> Unit = { _, _ -> }) {
        // Short timeouts — look spam must stay snappy and not pile up.
        io.execute {
            try {
                val url = URL("http://${host.ip}:${host.port}/look?x=$x&y=$y")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 600
                    readTimeout = 600
                    requestMethod = "GET"
                }
                val code = conn.responseCode
                conn.disconnect()
                onResult(code in 200..299, "HTTP $code")
            } catch (e: Exception) {
                onResult(false, e.message ?: "failed")
            }
        }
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
