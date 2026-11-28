package com.s23debug.menu

import java.io.IOException
import java.util.concurrent.TimeUnit

object Shell {
    data class Result(
        val code: Int,
        val out: String,
        val err: String,
        val timedOut: Boolean,
    )

    @Volatile
    private var root: Boolean? = null

    fun hasRoot(force: Boolean = false): Boolean {
        val cached = root
        if (!force && cached != null) return cached
        val result = run("id", asRoot = true, timeoutMs = 3500)
        if (result.timedOut) return false
        val ok = result.code == 0 && result.out.contains("uid=0")
        root = ok
        return ok
    }

    fun run(command: String, asRoot: Boolean = false, timeoutMs: Long = 8000): Result {
        val argv = if (asRoot) listOf("su", "-c", command) else listOf("sh", "-c", command)
        val process = try {
            ProcessBuilder(argv).start()
        } catch (e: IOException) {
            return Result(127, "", e.message ?: "could not start", timedOut = false)
        }
        val out = StringBuilder()
        val err = StringBuilder()
        val outThread = Thread { drain(process.inputStream, out) }
        val errThread = Thread { drain(process.errorStream, err) }
        outThread.start()
        errThread.start()
        val finished = try {
            process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            process.destroyForcibly()
            false
        }
        if (!finished) process.destroyForcibly()
        outThread.join(1000)
        errThread.join(1000)
        val code = if (!finished) 124 else try {
            process.exitValue()
        } catch (_: Exception) {
            -1
        }
        return Result(code, cap(out.toString()), cap(err.toString()), timedOut = !finished)
    }

    private fun drain(stream: java.io.InputStream, into: StringBuilder) {
        stream.bufferedReader().use { reader ->
            val buf = CharArray(2048)
            while (true) {
                val n = reader.read(buf)
                if (n < 0) break
                synchronized(into) { into.append(buf, 0, n) }
            }
        }
    }

    private fun cap(text: String): String {
        return if (text.length <= 200_000) text else text.take(200_000) + "\n…"
    }
}
