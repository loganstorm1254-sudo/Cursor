package com.isaaceyes.app

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/** Flat, low robotic confirmations via the device TTS engine. */
class RobotSpeak(
    context: Context,
    private val onSpeaking: (Boolean) -> Unit = {},
) : TextToSpeech.OnInitListener {
    private val ready = AtomicBoolean(false)
    private val tts = TextToSpeech(context.applicationContext, this)
    private var utteranceSeq = 0

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            ready.set(false)
            return
        }
        val lang = tts.setLanguage(Locale.US)
        if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.language = Locale.ENGLISH
        }
        // Brisk + high = sharper machine voice on Fire / stock engines.
        tts.setPitch(1.45f)
        tts.setSpeechRate(1.35f)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                onSpeaking(true)
            }

            override fun onDone(utteranceId: String?) {
                onSpeaking(false)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                onSpeaking(false)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                onSpeaking(false)
            }
        })
        ready.set(true)
    }

    fun sayEyesChanged(color: String) {
        say("eyes changed to $color")
    }

    fun say(line: String) {
        if (!ready.get() || line.isBlank()) return
        utteranceSeq += 1
        val id = "isaac-$utteranceSeq"
        val params = Bundle()
        tts.speak(line, TextToSpeech.QUEUE_FLUSH, params, id)
    }

    fun sayOnlineWhenReady() {
        // TTS init is async — retry briefly until ready.
        fun trySay(left: Int) {
            if (ready.get()) {
                say("online")
            } else if (left > 0) {
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    trySay(left - 1)
                }, 250L)
            }
        }
        trySay(20)
    }

    fun shutdown() {
        ready.set(false)
        try {
            tts.stop()
            tts.shutdown()
        } catch (_: Exception) {
            /* ignore */
        }
    }
}
