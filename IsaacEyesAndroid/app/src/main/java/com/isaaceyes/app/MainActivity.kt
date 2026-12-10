package com.isaaceyes.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.View
import android.view.WindowManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var eyes: EyesView
    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var listening = false
    private var lastColorAt = 0L
    private var lastColorName = ""

    private val micPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) startListening()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        eyes = EyesView(this)
        setContentView(eyes)

        WindowInsetsControllerCompat(window, eyes).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        @Suppress("DEPRECATION")
        eyes.systemUiVisibility =
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION

        ensureMicAndListen()
    }

    override fun onResume() {
        super.onResume()
        if (hasMicPermission()) startListening()
    }

    override fun onPause() {
        stopListening()
        super.onPause()
    }

    override fun onDestroy() {
        stopListening()
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun ensureMicAndListen() {
        if (hasMicPermission()) {
            startListening()
        } else {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun buildIntent(): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toString())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 8)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            // End utterance a bit faster / more aggressively capture short commands.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 400)
        }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            eyes.setListening(false)
            return
        }
        if (listening) return

        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { sr ->
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        eyes.setListening(true)
                    }

                    override fun onBeginningOfSpeech() {
                        eyes.setListening(true)
                    }

                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}

                    override fun onError(error: Int) {
                        listening = false
                        eyes.setListening(false)
                        val delay = when (error) {
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> 3000L
                            SpeechRecognizer.ERROR_CLIENT -> 400L
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 700L
                            else -> 350L
                        }
                        handler.postDelayed({ startListening() }, delay)
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val texts = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?: return
                        handleUtterances(texts)
                    }

                    override fun onResults(results: Bundle?) {
                        listening = false
                        val texts = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?: emptyList()
                        handleUtterances(texts)
                        handler.postDelayed({ startListening() }, 180L)
                    }
                })
            }
        }

        listening = true
        eyes.setListening(true)
        try {
            recognizer?.startListening(buildIntent())
        } catch (_: Exception) {
            listening = false
            eyes.setListening(false)
            handler.postDelayed({ startListening() }, 700L)
        }
    }

    private fun stopListening() {
        listening = false
        eyes.setListening(false)
        handler.removeCallbacksAndMessages(null)
        try {
            recognizer?.stopListening()
            recognizer?.cancel()
        } catch (_: Exception) {
            /* ignore */
        }
    }

    private fun handleUtterances(texts: List<String>) {
        for (text in texts) {
            val color = EyeColors.parseCommand(text) ?: continue
            val name = EyeColors.map.entries.firstOrNull { it.value == color }?.key ?: color.toString()
            val now = System.currentTimeMillis()
            if (name == lastColorName && now - lastColorAt < 1200L) return
            lastColorName = name
            lastColorAt = now
            eyes.setEyeColor(color)
            return
        }
    }
}
