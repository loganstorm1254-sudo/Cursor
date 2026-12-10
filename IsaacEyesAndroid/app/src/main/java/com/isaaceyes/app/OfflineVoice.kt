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
import org.vosk.android.StorageService
import java.util.concurrent.atomic.AtomicBoolean

class OfflineVoice(
    private val context: Context,
    private val onListening: (Boolean) -> Unit,
    private val onColor: (Int) -> Unit,
    private val onStatus: (String) -> Unit,
) : RecognitionListener {
    private val main = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var service: SpeechService? = null
    private val started = AtomicBoolean(false)
    private var lastColorAt = 0L
    private var lastColor = 0

    fun start() {
        if (started.getAndSet(true)) return
        main.post { onStatus("loading voice") }
        StorageService.unpack(
            context,
            "model-en-us",
            "model",
            { unpackedModel ->
                try {
                    model = unpackedModel
                    val recognizer = Recognizer(unpackedModel, 16000.0f, buildGrammar())
                    service = SpeechService(recognizer, 16000.0f).also {
                        it.startListening(this@OfflineVoice)
                    }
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
            },
            {
                started.set(false)
                main.post {
                    onListening(false)
                    onStatus("voice failed")
                }
            },
        )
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
