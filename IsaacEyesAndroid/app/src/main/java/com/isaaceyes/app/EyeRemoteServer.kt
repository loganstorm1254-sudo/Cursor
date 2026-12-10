package com.isaaceyes.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * LAN remote for Isaac Eyes.
 * HTTP :[httpPort]  GET /ping  |  GET|POST /color?name=blue
 * UDP beacon on [udpPort] so the phone controller can discover this tablet.
 */
class EyeRemoteServer(
    private val context: Context,
    private val onColor: (String) -> Unit,
    private val onStatus: (String) -> Unit,
    private val httpPort: Int = HTTP_PORT,
    private val udpPort: Int = UDP_PORT,
) {
    companion object {
        const val HTTP_PORT = 8765
        const val UDP_PORT = 8766
        const val BEACON_PREFIX = "ISAAC_EYES"
    }

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newCachedThreadPool()
    private val running = AtomicBoolean(false)
    private var httpServer: ServerSocket? = null
    private var beaconSocket: DatagramSocket? = null

    fun start() {
        if (running.getAndSet(true)) return
        io.execute { serveHttp() }
        io.execute { broadcastBeacon() }
        main.post {
            val ip = localIpv4() ?: "wifi?"
            onStatus("control $ip:$httpPort")
        }
    }

    fun stop() {
        running.set(false)
        try {
            httpServer?.close()
        } catch (_: Exception) {
            /* ignore */
        }
        httpServer = null
        try {
            beaconSocket?.close()
        } catch (_: Exception) {
            /* ignore */
        }
        beaconSocket = null
    }

    fun localIpv4(): String? {
        // Prefer Wi-Fi IPv4.
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val network = cm.activeNetwork
                val props: LinkProperties? = cm.getLinkProperties(network)
                props?.linkAddresses?.forEach { la ->
                    val a = la.address
                    if (a is Inet4Address && !a.isLoopbackAddress) return a.hostAddress
                }
            }
        } catch (_: Exception) {
            /* fall through */
        }
        try {
            @Suppress("DEPRECATION")
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val ip = wifi.connectionInfo.ipAddress
            if (ip != 0) {
                return String.format(
                    "%d.%d.%d.%d",
                    ip and 0xff,
                    ip shr 8 and 0xff,
                    ip shr 16 and 0xff,
                    ip shr 24 and 0xff,
                )
            }
        } catch (_: Exception) {
            /* fall through */
        }
        try {
            val en = NetworkInterface.getNetworkInterfaces() ?: return null
            while (en.hasMoreElements()) {
                val ni = en.nextElement()
                if (!ni.isUp || ni.isLoopback) continue
                val addrs = ni.inetAddresses
                while (addrs.hasMoreElements()) {
                    val a = addrs.nextElement()
                    if (a is Inet4Address && !a.isLoopbackAddress) return a.hostAddress
                }
            }
        } catch (_: SocketException) {
            /* ignore */
        }
        return null
    }

    private fun serveHttp() {
        try {
            val server = ServerSocket(httpPort)
            httpServer = server
            while (running.get()) {
                val socket = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                io.execute { handleClient(socket) }
            }
        } catch (_: Exception) {
            main.post { onStatus("control server failed") }
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 4000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            // Drain headers (and optional tiny body we don't need for GET).
            var contentLength = 0
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                }
            }
            if (contentLength in 1..2048) {
                val body = CharArray(contentLength)
                reader.read(body, 0, contentLength)
            }

            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0)?.uppercase() ?: "GET"
            val pathQuery = parts.getOrNull(1) ?: "/"
            val path = pathQuery.substringBefore("?")
            val query = pathQuery.substringAfter("?", "")

            when {
                path == "/ping" || path == "/" -> {
                    respond(socket, 200, """{"ok":true,"app":"IsaacEyes","port":$httpPort}""")
                }
                path == "/color" && (method == "GET" || method == "POST") -> {
                    val name = queryParam(query, "name")
                        ?: queryParam(query, "c")
                        ?: queryParam(query, "color")
                    val resolved = name?.let { EyeColors.resolveColorName(it) }
                    if (resolved == null) {
                        respond(socket, 400, """{"ok":false,"error":"unknown color"}""")
                    } else {
                        main.post { onColor(resolved) }
                        respond(socket, 200, """{"ok":true,"color":"$resolved"}""")
                    }
                }
                path == "/colors" -> {
                    val list = EyeColors.commandNames.joinToString(",") { "\"$it\"" }
                    respond(socket, 200, """{"ok":true,"colors":[$list]}""")
                }
                else -> respond(socket, 404, """{"ok":false,"error":"not found"}""")
            }
        } catch (_: Exception) {
            /* ignore bad clients */
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
                /* ignore */
            }
        }
    }

    private fun queryParam(query: String, key: String): String? {
        if (query.isBlank()) return null
        for (part in query.split("&")) {
            val k = part.substringBefore("=")
            val v = part.substringAfter("=", "")
            if (k.equals(key, ignoreCase = true) && v.isNotBlank()) {
                return java.net.URLDecoder.decode(v, "UTF-8")
            }
        }
        return null
    }

    private fun respond(socket: Socket, code: Int, json: String) {
        val reason = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            else -> "Not Found"
        }
        val body = json.toByteArray(StandardCharsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Connection: close\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("\r\n")
        }
        OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8).use { out ->
            out.write(header)
            out.flush()
        }
        socket.getOutputStream().write(body)
        socket.getOutputStream().flush()
    }

    private fun broadcastBeacon() {
        try {
            val sock = DatagramSocket()
            sock.broadcast = true
            beaconSocket = sock
            val broadcast = InetAddress.getByName("255.255.255.255")
            while (running.get()) {
                val ip = localIpv4() ?: "0.0.0.0"
                val payload = "$BEACON_PREFIX;v1;$httpPort;$ip".toByteArray(StandardCharsets.UTF_8)
                try {
                    sock.send(DatagramPacket(payload, payload.size, broadcast, udpPort))
                } catch (_: Exception) {
                    /* wifi may flap */
                }
                try {
                    Thread.sleep(1500L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        } catch (_: Exception) {
            /* ignore */
        }
    }
}
