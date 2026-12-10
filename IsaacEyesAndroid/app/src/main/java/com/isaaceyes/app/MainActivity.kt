package com.isaaceyes.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : AppCompatActivity() {
    private lateinit var eyes: EyesView
    private lateinit var status: TextView
    private var voice: OfflineVoice? = null

    private val micPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) startOfflineVoice() else status.text = "mic denied"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        eyes = EyesView(this)
        status = TextView(this).apply {
            setTextColor(Color.parseColor("#66AADDFF"))
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            text = "…"
            gravity = Gravity.START
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#050608"))
            addView(
                eyes,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
            addView(
                status,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.START,
                ),
            )
        }
        setContentView(root)

        WindowInsetsControllerCompat(window, root).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        @Suppress("DEPRECATION")
        root.systemUiVisibility =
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
        if (hasMicPermission() && voice == null) startOfflineVoice()
    }

    override fun onPause() {
        voice?.stop()
        voice = null
        super.onPause()
    }

    override fun onDestroy() {
        voice?.stop()
        voice = null
        super.onDestroy()
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            v.toFloat(),
            resources.displayMetrics,
        ).toInt()

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun ensureMicAndListen() {
        if (hasMicPermission()) {
            startOfflineVoice()
        } else {
            status.text = "need mic"
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startOfflineVoice() {
        if (voice != null) return
        status.text = "loading voice"
        voice = OfflineVoice(
            context = this,
            onListening = { active -> eyes.setListening(active) },
            onCommand = { name -> eyes.setEyeCommand(name) },
            onStatus = { msg -> status.text = msg },
        ).also { it.start() }
    }
}
