package com.photobank.vault

import android.content.Context
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class BankServer(
    private val context: Context,
    private val pinProvider: () -> String,
    private val onStored: (String) -> Unit,
) {
    private val running = AtomicBoolean(false)
    private val pool = Executors.newFixedThreadPool(3)
    private var server: ServerSocket? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        val socket = ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(BankProtocol.PORT))
        server = socket
        pool.execute {
            while (running.get()) {
                try {
                    val client = socket.accept()
                    pool.execute { handle(client) }
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }
    }

    fun stop() {
        running.set(false)
        try {
            server?.close()
        } catch (_: Exception) {
        }
        server = null
    }

    private fun handle(client: Socket) {
        try {
            client.soTimeout = 10 * 60 * 1000
            client.tcpNoDelay = true
            client.use { socket ->
                val input = socket.getInputStream()
                val request = HttpBody.readHead(input) ?: return
                val output = socket.getOutputStream()
                fun reply(code: Int, body: String, type: String = "text/plain") {
                    val bytes = body.toByteArray()
                    val reason = if (code == 200) "OK" else "ERR"
                    val head = buildString {
                        append("HTTP/1.1 $code $reason\r\n")
                        append("Content-Type: $type\r\n")
                        append("Content-Length: ${bytes.size}\r\n")
                        append("Access-Control-Allow-Origin: *\r\n")
                        append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
                        append("Access-Control-Allow-Headers: Content-Type, X-PhotoBank-Pin, X-PhotoBank-Name\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    output.write(head.toByteArray())
                    output.write(bytes)
                    output.flush()
                }
                if (request.line.startsWith("OPTIONS ")) {
                    reply(200, "")
                    return
                }
                if (request.line.startsWith("GET /health")) {
                    reply(200, "ok")
                    return
                }
                if (!request.line.startsWith("POST /upload")) {
                    reply(404, "not found")
                    return
                }
                val pin = request.headers[BankProtocol.PIN_HEADER.lowercase()].orEmpty()
                if (pin != pinProvider().trim()) {
                    reply(401, "bad pin")
                    return
                }
                if (request.headers["expect"]?.contains("100-continue", ignoreCase = true) == true) {
                    output.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray())
                    output.flush()
                }
                val rawName = request.headers[BankProtocol.NAME_HEADER.lowercase()].orEmpty().ifBlank { "upload.bin" }
                val name = rawName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifBlank { "upload.bin" }
                val mime = request.headers["content-type"].orEmpty().substringBefore(';').trim().ifBlank { "application/octet-stream" }
                val bank = MediaBank(context)
                val saved = bank.open(name, mime)
                try {
                    val written = HttpBody.copyBody(input, request.headers, saved.output)
                    if (written <= 0L) error("empty upload")
                    saved.finish()
                    onStored(name)
                    reply(200, "stored $written")
                } catch (error: Exception) {
                    saved.abort()
                    reply(500, error.message ?: "store failed")
                }
            }
        } catch (_: Exception) {
            // One bad upload must not take the bank process down.
        }
    }
}
