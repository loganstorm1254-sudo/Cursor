package app.emu.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import app.emu.ipa.IpaZip
import app.emu.runtime.Machine
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** One chosen IPA, inside an early iPod-style screen. */
class PlayerActivity : AppCompatActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var machine: Machine? = null
    private var screen: DeviceView? = null
    private var statusView: TextView? = null
    @Volatile private var alive = true
    private val posted = AtomicInteger()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val path = intent.getStringExtra("ipa")
        val file = path?.let { File(it) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF000000.toInt())
            setPadding(dp(16), dp(18), dp(16), dp(12))
        }
        val back = TextView(this).apply {
            text = "‹ Library"
            setTextColor(0xFFF5F5F7.toInt())
            textSize = 18f
            setOnClickListener { finish() }
        }
        val title = TextView(this).apply {
            text = file?.nameWithoutExtension ?: "emu"
            setTextColor(0xFFF5F5F7.toInt())
            textSize = 22f
            setPadding(0, dp(8), 0, 0)
        }
        val status = TextView(this).apply {
            text = "Starting…"
            setTextColor(0xFFF5F5F7.toInt())
            textSize = 15f
            setPadding(0, dp(4), 0, dp(10))
        }
        statusView = status
        val device = DeviceView(this)
        screen = device
        root.addView(back)
        root.addView(title)
        root.addView(status)
        root.addView(device, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)

        if (file == null || !file.exists()) {
            status.text = "That IPA is no longer in the folder."
            return
        }
        thread(name = "emu-boot") {
            try {
                val bytes = file.readBytes()
                val ipa = IpaZip.read(bytes)
                handler.post { title.text = ipa.displayName }
                val session = Machine(ipa)
                session.boot()
                publish(session, device)
                while (alive && session.running) {
                    val started = System.nanoTime()
                    val idle = session.tick()
                    publish(session, device)
                    if (!alive || !session.running) break
                    if (idle) {
                        val spent = (System.nanoTime() - started) / 1_000_000
                        if (spent < 16) Thread.sleep(16 - spent)
                    }
                }
            } catch (e: Throwable) {
                handler.post {
                    status.text = "Could not start: ${e.message ?: e.javaClass.simpleName}"
                    device.showNotice(status.text.toString())
                }
            }
        }
    }

    private fun publish(session: Machine, device: DeviceView) {
        val frame = IntArray(session.pixels.size)
        session.copyPixels(frame)
        val text = session.status
        val running = session.running
        val id = posted.incrementAndGet()
        handler.post {
            if (id != posted.get()) return@post
            machine = session
            statusView?.text = text
            device.presentPixels(frame, running, text)
        }
    }

    override fun onDestroy() {
        alive = false
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private inner class DeviceView(context: android.content.Context) : View(context) {
        private val bmp = Bitmap.createBitmap(320, 480, Bitmap.Config.ARGB_8888)
        private val bezel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1C1C1E.toInt() }
        private val glass = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt() }
        private val home = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF2C2C2E.toInt()
            style = Paint.Style.STROKE
            strokeWidth = dp(3).toFloat()
        }
        private val screenRect = RectF()

        fun presentPixels(pixels: IntArray, running: Boolean, text: String) {
            bmp.setPixels(pixels, 0, 320, 0, 0, 320, 480)
            if (!running) drawNotice(text)
            invalidate()
        }

        fun showNotice(text: String) {
            drawNotice(text)
            invalidate()
        }

        private fun drawNotice(text: String) {
            if (text.isBlank()) return
            val canvas = Canvas(bmp)
            val shade = Paint().apply { color = 0xF0000000.toInt() }
            canvas.drawRect(10f, 36f, 310f, 444f, shade)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFF5F5F7.toInt()
                textSize = 16f
            }
            var y = 64f
            val line = StringBuilder()
            for (word in text.split(' ')) {
                val next = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(next) > 280f && line.isNotEmpty()) {
                    canvas.drawText(line.toString(), 22f, y, paint)
                    y += 22f
                    line.clear()
                    line.append(word)
                } else {
                    line.clear()
                    line.append(next)
                }
            }
            if (line.isNotEmpty() && y < 430f) canvas.drawText(line.toString(), 22f, y, paint)
        }

        override fun onDraw(canvas: Canvas) {
            val pad = dp(18).toFloat()
            val bezelRect = RectF(pad, dp(8).toFloat(), width - pad, height - dp(8).toFloat())
            canvas.drawRoundRect(bezelRect, dp(36).toFloat(), dp(36).toFloat(), bezel)
            val inset = dp(14).toFloat()
            val screenBottom = bezelRect.bottom - dp(54)
            screenRect.set(bezelRect.left + inset, bezelRect.top + inset, bezelRect.right - inset, screenBottom)
            canvas.drawRoundRect(screenRect, dp(4).toFloat(), dp(4).toFloat(), glass)
            canvas.drawBitmap(bmp, null, screenRect, null)
            val r = dp(16).toFloat()
            val cy = (screenBottom + bezelRect.bottom) / 2f
            canvas.drawCircle(width / 2f, cy, r, home)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val m = machine ?: return true
            if (screenRect.width() <= 0f) return true
            val x = ((event.x - screenRect.left) / screenRect.width() * 320f).toInt()
            val y = ((event.y - screenRect.top) / screenRect.height() * 480f).toInt()
            when (event.action) {
                MotionEvent.ACTION_DOWN -> m.touchDown(x, y)
                MotionEvent.ACTION_MOVE -> m.touchMove(x, y)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> m.touchUp(x, y)
            }
            return true
        }
    }
}
