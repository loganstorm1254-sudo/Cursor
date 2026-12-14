package com.photobank.vault

import android.content.Context
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.InputStreamReader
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
        client.soTimeout = 120_000
        client.use { socket ->
            val input = BufferedInputStream(socket.getInputStream())
            val reader = BufferedReader(InputStreamReader(input, Charsets.ISO_8859_1))
            val request = reader.readLine() ?: return
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val split = line.indexOf(':')
                if (split > 0) headers[line.substring(0, split).trim().lowercase()] = line.substring(split + 1).trim()
            }
            val output = socket.getOutputStream()
            fun reply(code: Int, body: String) {
                val bytes = body.toByteArray()
                val head = "HTTP/1.1 $code ${if (code == 200) "OK" else "ERR"}\r\nContent-Type: text/plain\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                output.write(head.toByteArray())
                output.write(bytes)
                output.flush()
            }
            if (request.startsWith("GET /health")) {
                reply(200, "ok")
                return
            }
            if (!request.startsWith("POST /upload")) {
                reply(404, "not found")
                return
            }
            val pin = headers[BankProtocol.PIN_HEADER.lowercase()].orEmpty()
            if (pin != pinProvider().trim()) {
                reply(401, "bad pin")
                return
            }
            val length = headers["content-length"]?.toLongOrNull() ?: -1L
            if (length <= 0L || length > 2L * 1024 * 1024 * 1024) {
                reply(400, "bad length")
                return
            }
            val rawName = headers[BankProtocol.NAME_HEADER.lowercase()].orEmpty().ifBlank { "upload.bin" }
            val name = rawName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
            val mime = headers["content-type"].orEmpty().ifBlank { "application/octet-stream" }
            try {
                val limited = LimitedStream(input, length)
                MediaBank(context).save(name, mime, limited)
                onStored(name)
                reply(200, "stored")
            } catch (error: Exception) {
                reply(500, error.message ?: "store failed")
            }
        }
    }

    private class LimitedStream(
        private val source: BufferedInputStream,
        private var remaining: Long,
    ) : java.io.InputStream() {
        override fun read(): Int {
            if (remaining <= 0) return -1
            val value = source.read()
            if (value >= 0) remaining--
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (remaining <= 0) return -1
            val count = source.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
            if (count > 0) remaining -= count
            return count
        }
    }
}
