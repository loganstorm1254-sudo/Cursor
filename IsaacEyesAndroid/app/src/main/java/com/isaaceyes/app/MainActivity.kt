package com.isaaceyes.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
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
    private lateinit var root: FrameLayout
    private var voice: OfflineVoice? = null
    private var robot: RobotSpeak? = null
    private var insetsController: WindowInsetsControllerCompat? = null

    private val micPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) startOfflineVoice() else status.text = "mic denied"
        enterImmersive()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        eyes = EyesView(this)
        status = TextView(this).apply {
            setTextColor(Color.parseColor("#66AADDFF"))
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            text = "…"
            gravity = Gravity.START
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

        root = FrameLayout(this).apply {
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

        insetsController = WindowInsetsControllerCompat(window, root).apply {
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        // Fire OS / older APIs: re-hide if bars sneak back.
        @Suppress("DEPRECATION")
        root.setOnSystemUiVisibilityChangeListener { visibility ->
            if (visibility and View.SYSTEM_UI_FLAG_FULLSCREEN == 0) {
                enterImmersive()
            }
        }

        enterImmersive()
        robot = RobotSpeak(this) { speaking ->
            if (speaking) {
                // Cover the spoken line so the mic does not re-trigger.
                voice?.muteFor(3500L)
            } else {
                voice?.muteFor(400L)
                enterImmersive()
            }
        }
        ensureMicAndListen()
    }

    override fun onResume() {
        super.onResume()
        enterImmersive()
        if (hasMicPermission() && voice == null) startOfflineVoice()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersive()
    }

    override fun onPause() {
        voice?.stop()
        voice = null
        super.onPause()
    }

    override fun onDestroy() {
        voice?.stop()
        voice = null
        robot?.shutdown()
        robot = null
        super.onDestroy()
    }

    private fun enterImmersive() {
        insetsController?.hide(WindowInsetsCompat.Type.systemBars())
        insetsController?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LOW_PROFILE)

        if (::root.isInitialized) {
            @Suppress("DEPRECATION")
            root.systemUiVisibility =
                (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
        }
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
            onCommand = { name ->
                eyes.setEyeCommand(name)
                voice?.muteFor(3500L)
                robot?.sayEyesChanged(name)
            },
            onStatus = { msg -> status.text = msg },
        ).also { it.start() }
    }
}
