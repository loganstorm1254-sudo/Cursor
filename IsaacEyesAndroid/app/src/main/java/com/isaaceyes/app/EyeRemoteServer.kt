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
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * LAN remote for Isaac Eyes.
 * HTTP :8765 — discrete commands (color / pulse / stop / ping)
 * UDP  :8766 — discovery beacon
 * UDP  :8767 — realtime LOOK;x;y from phone (no TCP handshake = not janky)
 */
class EyeRemoteServer(
    private val context: Context,
    private val onAction: (EyeAction) -> Unit,
    private val onStatus: (String) -> Unit,
    private val httpPort: Int = HTTP_PORT,
    private val beaconPort: Int = BEACON_PORT,
    private val lookPort: Int = LOOK_PORT,
) {
    companion object {
        const val HTTP_PORT = 8765
        const val BEACON_PORT = 8766
        const val LOOK_PORT = 8767
        const val BEACON_PREFIX = "ISAAC_EYES"
    }

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newCachedThreadPool()
    private val running = AtomicBoolean(false)
    private var httpServer: ServerSocket? = null
    private var beaconSocket: DatagramSocket? = null
    private var lookSocket: DatagramSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    /** Latest look sample — flushed to UI at ~30Hz so UDP floods can't ANR the app. */
    private val pendingLook = AtomicReference<Pair<Float, Float>?>(null)
    private val lookFlushPosted = AtomicBoolean(false)

    fun start() {
        if (running.getAndSet(true)) return
        acquireMulticastLock()
        io.execute { serveHttp() }
        io.execute { broadcastBeacon() }
        io.execute { listenLook() }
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
        try {
            lookSocket?.close()
        } catch (_: Exception) {
            /* ignore */
        }
        lookSocket = null
        try {
            multicastLock?.release()
        } catch (_: Exception) {
            /* ignore */
        }
        multicastLock = null
    }

    private fun acquireMulticastLock() {
        try {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicastLock = wifi.createMulticastLock("isaac-eyes-remote").apply {
                setReferenceCounted(true)
                acquire()
            }
        } catch (_: Exception) {
            /* optional */
        }
    }

    fun localIpv4(): String? {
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

    private fun listenLook() {
        try {
            val sock = DatagramSocket(null).apply {
                reuseAddress = true
                // Short timeout so we can exit cleanly; receive is still event-driven.
                soTimeout = 250
                receiveBufferSize = 64 * 1024
                bind(InetSocketAddress(lookPort))
            }
            lookSocket = sock
            val buf = ByteArray(128)
            while (running.get()) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    sock.receive(packet)
                    val text = String(packet.data, 0, packet.length, StandardCharsets.UTF_8).trim()
                    // LOOK;x;y
                    if (!text.startsWith("LOOK;")) continue
                    val parts = text.split(";")
                    val x = parts.getOrNull(1)?.toFloatOrNull() ?: continue
                    val y = parts.getOrNull(2)?.toFloatOrNull() ?: continue
                    pendingLook.set(x to y)
                    scheduleLookFlush()
                } catch (_: Exception) {
                    /* timeout */
                }
            }
        } catch (_: Exception) {
            /* ignore */
        }
    }

    private fun scheduleLookFlush() {
        if (!lookFlushPosted.compareAndSet(false, true)) return
        main.post {
            try {
                // Drain at most one UI update per frame tick; keep reading latest sample.
                var guard = 0
                while (guard++ < 2) {
                    val sample = pendingLook.getAndSet(null) ?: break
                    onAction(EyeAction.Look(sample.first, sample.second))
                }
            } finally {
                lookFlushPosted.set(false)
                // If packets arrived during flush, schedule once more.
                if (pendingLook.get() != null) scheduleLookFlush()
            }
        }
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 4000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
            val requestLine = reader.readLine() ?: return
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
            val pathQuery = parts.getOrNull(1) ?: "/"
            val path = pathQuery.substringBefore("?")
            val query = pathQuery.substringAfter("?", "")

            when (path) {
                "/ping", "/" -> {
                    respond(socket, 200, """{"ok":true,"app":"IsaacEyes","port":$httpPort,"look":$lookPort}""")
                }
                "/color" -> {
                    val left = queryParam(query, "left")
                    val right = queryParam(query, "right")
                    val name = queryParam(query, "name")
                        ?: queryParam(query, "c")
                        ?: queryParam(query, "color")
                    val action = when {
                        left != null && right != null -> {
                            val l = EyeColors.resolveColorName(left)
                            val r = EyeColors.resolveColorName(right)
                            if (l == null || r == null || l == "multi" || r == "multi") null
                            else EyeAction.ColorSplit(l, r)
                        }
                        name != null -> EyeColors.resolveColorName(name)?.let { EyeAction.ColorBoth(it) }
                        else -> null
                    }
                    if (action == null) {
                        respond(socket, 400, """{"ok":false,"error":"unknown color"}""")
                    } else {
                        main.post { onAction(action) }
                        respond(socket, 200, """{"ok":true,"action":"${action.statusLine()}"}""")
                    }
                }
                "/mood" -> {
                    val name = queryParam(query, "name")?.lowercase()
                    if (name == null || name !in EyeColors.moods) {
                        respond(socket, 400, """{"ok":false,"error":"unknown mood"}""")
                    } else {
                        val action = EyeAction.Mood(name)
                        main.post { onAction(action) }
                        respond(socket, 200, """{"ok":true,"mood":"$name"}""")
                    }
                }
                "/scene" -> {
                    val name = queryParam(query, "name")?.lowercase()
                    if (name == null || name !in EyeColors.scenes) {
                        respond(socket, 400, """{"ok":false,"error":"unknown scene"}""")
                    } else {
                        val action = EyeAction.Scene(name)
                        main.post { onAction(action) }
                        respond(socket, 200, """{"ok":true,"scene":"$name"}""")
                    }
                }
                "/look" -> {
                    // Kept for compatibility; prefer UDP LOOK.
                    val x = queryParam(query, "x")?.toFloatOrNull() ?: 0f
                    val y = queryParam(query, "y")?.toFloatOrNull() ?: 0f
                    main.post { onAction(EyeAction.Look(x, y)) }
                    respond(socket, 200, """{"ok":true,"look":true}""")
                }
                "/pulse" -> {
                    val on = when (queryParam(query, "on")?.lowercase()) {
                        "0", "false", "off" -> false
                        else -> true
                    }
                    main.post { onAction(EyeAction.Pulse(on)) }
                    respond(socket, 200, """{"ok":true,"pulse":$on}""")
                }
                "/stop" -> {
                    main.post { onAction(EyeAction.Stop) }
                    respond(socket, 200, """{"ok":true,"stop":true}""")
                }
                "/colors" -> {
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
                // ISAAC_EYES;v1;httpPort;ip;lookPort
                val payload = "$BEACON_PREFIX;v1;$httpPort;$ip;$lookPort"
                    .toByteArray(StandardCharsets.UTF_8)
                try {
                    sock.send(DatagramPacket(payload, payload.size, broadcast, beaconPort))
                } catch (_: Exception) {
                    /* wifi may flap */
                }
                try {
                    Thread.sleep(1000L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        } catch (_: Exception) {
            /* ignore */
        }
    }
}
