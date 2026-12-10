package com.isaaceyes.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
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
    private val onColor: (Int) -> Unit,
    private val onStatus: (String) -> Unit,
) : RecognitionListener {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var model: Model? = null
    private var service: SpeechService? = null
    private val started = AtomicBoolean(false)
    private var lastColorAt = 0L
    private var lastColor = 0

    fun start() {
        if (started.getAndSet(true)) return
        main.post { onStatus("preparing voice…") }
        io.execute {
            try {
                val modelDir = ensureModel()
                val m = Model(modelDir.absolutePath)
                model = m
                val recognizer = Recognizer(m, 16000.0f, buildGrammar())
                val speech = SpeechService(recognizer, 16000.0f)
                service = speech
                speech.startListening(this)
                main.post {
                    onListening(true)
                    onStatus("listening")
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

    private fun buildGrammar(): String {
        val phrases = JSONArray()
        for (color in EyeColors.map.keys) {
            phrases.put("hey robot eyes $color")
            phrases.put("hey robot eye $color")
            phrases.put("hi robot eyes $color")
            phrases.put("okay robot eyes $color")
            phrases.put("ok robot eyes $color")
            phrases.put("hey robot $color")
            phrases.put("eyes $color")
            phrases.put("eye $color")
        }
        return phrases.toString()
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
        handleHypothesis(hypothesis)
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
                onStatus("listening")
            } catch (_: Exception) {
                stop()
                start()
            }
        }
    }

    private fun handleHypothesis(hypothesis: String?) {
        if (hypothesis.isNullOrBlank()) return
        val text = try {
            JSONObject(hypothesis).optString("text", "").ifBlank { hypothesis }
        } catch (_: Exception) {
            hypothesis
        }
        if (text.isBlank()) return

        val color = EyeColors.parseCommand(text) ?: return
        val now = System.currentTimeMillis()
        if (color == lastColor && now - lastColorAt < 1200L) return
        lastColor = color
        lastColorAt = now
        main.post {
            onColor(color)
            onStatus("heard")
        }
    }
}
