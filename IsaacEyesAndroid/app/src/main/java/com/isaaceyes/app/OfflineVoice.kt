package com.isaaceyes.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream

class OfflineVoice(
    private val context: Context,
    private val onListening: (Boolean) -> Unit,
    private val onCommand: (EyeAction) -> Unit,
    private val onStatus: (String) -> Unit,
) : RecognitionListener {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var model: Model? = null
    private var service: SpeechService? = null
    private val started = AtomicBoolean(false)
    private var lastCommandAt = 0L
    private var lastCommand = ""
    /** Ignore mic results while TTS is speaking (avoids feedback loops). */
    @Volatile
    private var mutedUntil = 0L

    fun muteFor(ms: Long) {
        mutedUntil = System.currentTimeMillis() + ms.coerceAtLeast(0L)
    }

    fun start() {
        if (started.getAndSet(true)) return
        main.post { onStatus("preparing voice…") }
        io.execute {
            try {
                val modelDir = ensureModel()
                val m = Model(modelDir.absolutePath)
                model = m
                // Free-form recognition (no grammar). A tiny grammar of only
                // "whiskey eyes {color}" force-fits any speech into a command,
                // so bare "eyes blue" was falsely accepted.
                val recognizer = Recognizer(m, 16000.0f)
                val speech = SpeechService(recognizer, 16000.0f)
                service = speech
                speech.startListening(this)
                main.post {
                    onListening(true)
                    onStatus("listening — whiskey eyes {color}")
                }
            } catch (e: Exception) {
                started.set(false)
                main.post {
                    onListening(false)
                    onStatus("voice failed")
                }
            }
        }
    }

    private fun ensureModel(): File {
        val root = File(context.filesDir, "vosk-model-en")
        val marker = File(root, "am/final.mdl")
        if (marker.exists()) return root

        root.mkdirs()
        main.post { onStatus("downloading voice…") }
        val zipFile = File(context.cacheDir, "vosk-model.zip")
        download(
            "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
            zipFile,
        ) { pct ->
            main.post { onStatus("downloading voice $pct%") }
        }

        main.post { onStatus("unpacking voice…") }
        unzip(zipFile, context.filesDir)
        val extracted = File(context.filesDir, "vosk-model-small-en-us-0.15")
        if (root.exists()) root.deleteRecursively()
        if (!extracted.renameTo(root)) {
            extracted.copyRecursively(root, overwrite = true)
            extracted.deleteRecursively()
        }
        zipFile.delete()
        require(File(root, "am/final.mdl").exists()) { "model missing after unpack" }
        return root
    }

    private fun download(url: String, dest: File, onProgress: (Int) -> Unit) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30000
            readTimeout = 60000
            instanceFollowRedirects = true
        }
        conn.connect()
        val total = conn.contentLengthLong.coerceAtLeast(1L)
        BufferedInputStream(conn.inputStream).use { input ->
            FileOutputStream(dest).use { output ->
                val buf = ByteArray(64 * 1024)
                var read: Int
                var done = 0L
                var lastPct = -1
                while (input.read(buf).also { read = it } != -1) {
                    output.write(buf, 0, read)
                    done += read
                    val pct = ((done * 100) / total).toInt().coerceIn(0, 100)
                    if (pct != lastPct) {
                        lastPct = pct
                        onProgress(pct)
                    }
                }
            }
        }
        conn.disconnect()
    }

    private fun unzip(zip: File, destDir: File) {
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val out = File(destDir, entry.name)
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    out.outputStream().use { zis.copyTo(it) }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    fun stop() {
        started.set(false)
        try {
            service?.stop()
            service?.shutdown()
        } catch (_: Exception) {
            /* ignore */
        }
        service = null
        try {
            model?.close()
        } catch (_: Exception) {
            /* ignore */
        }
        model = null
        main.post { onListening(false) }
    }

    override fun onPartialResult(hypothesis: String?) {
        // Ignore partials — they fire on normal speech and caused false triggers / hangs.
    }

    override fun onResult(hypothesis: String?) {
        handleHypothesis(hypothesis)
    }

    override fun onFinalResult(hypothesis: String?) {
        handleHypothesis(hypothesis)
    }

    override fun onError(exception: Exception?) {
        main.post {
            onListening(false)
            onStatus("voice error — retrying")
        }
        main.postDelayed({
            stop()
            start()
        }, 900L)
    }

    override fun onTimeout() {
        main.post {
            try {
                service?.startListening(this)
                onListening(true)
                onStatus("listening — whiskey eyes {color}")
            } catch (_: Exception) {
                stop()
                start()
            }
        }
    }

    private fun handleHypothesis(hypothesis: String?) {
        if (hypothesis.isNullOrBlank()) return
        if (System.currentTimeMillis() < mutedUntil) return
        val text = try {
            JSONObject(hypothesis).optString("text", "").ifBlank { hypothesis }
        } catch (_: Exception) {
            hypothesis
        }
        if (text.isBlank()) return

        val action = EyeColors.parseCommand(text) ?: return
        val key = action.statusLine()
        val now = System.currentTimeMillis()
        if (key == lastCommand && now - lastCommandAt < 1500L) return
        lastCommand = key
        lastCommandAt = now
        main.post {
            onCommand(action)
            onStatus("heard: whiskey eyes $key")
        }
        main.postDelayed({
            onStatus("listening — whiskey eyes {cmd}")
        }, 1600L)
    }
}
