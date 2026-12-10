package com.isaaceyes.controller

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.TypedValue
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.ToggleButton
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.abs

class MainActivity : AppCompatActivity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var ipField: EditText
    private var host: EyeClient.Host? = null
    private var scanning = false

    private var splitMode = false
    private var splitLeft: String? = null
    private var pulseOn = false
    private var lastLookSent = 0L
    private var lastLookX = 0f
    private var lastLookY = 0f

    private val colors: List<Pair<String, Int>> = listOf(
        "blue" to Color.parseColor("#3AA0FF"),
        "red" to Color.parseColor("#FF3B3B"),
        "green" to Color.parseColor("#2FD67B"),
        "yellow" to Color.parseColor("#FFD400"),
        "purple" to Color.parseColor("#A855FF"),
        "orange" to Color.parseColor("#FF8A1F"),
        "white" to Color.parseColor("#EEF3F8"),
        "cyan" to Color.parseColor("#22D3EE"),
        "pink" to Color.parseColor("#FF4F9A"),
        "teal" to Color.parseColor("#14B8A6"),
        "lime" to Color.parseColor("#A3E635"),
        "magenta" to Color.parseColor("#E879F9"),
        "gold" to Color.parseColor("#F5C518"),
        "navy" to Color.parseColor("#1E4FD6"),
        "sky" to Color.parseColor("#7DD3FC"),
        "violet" to Color.parseColor("#8B5CF6"),
        "coral" to Color.parseColor("#FF6F61"),
        "crimson" to Color.parseColor("#DC143C"),
        "amber" to Color.parseColor("#F59E0B"),
        "mint" to Color.parseColor("#5EEAD4"),
        "multi" to Color.parseColor("#FFFFFF"),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        status = TextView(this).apply {
            setTextColor(Color.parseColor("#A8C7E7"))
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            text = "looking for Isaac Eyes…"
            setPadding(0, 0, 0, dp(10))
        }

        ipField = EditText(this).apply {
            hint = "tablet IP (optional)"
            setHintTextColor(Color.parseColor("#557799"))
            setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_TEXT
            setBackgroundColor(Color.parseColor("#152033"))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setSingleLine()
        }

        val connectBtn = ghostBtn("Connect") { connectManual() }
        val scanBtn = ghostBtn("Scan Wi‑Fi") { startScan() }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(connectBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            })
            addView(scanBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }

        val joystick = JoystickView(this).apply {
            onMove = { x, y -> sendLook(x, y) }
        }

        val pulseBtn = ghostBtn("Pulse") {
            pulseOn = !pulseOn
            withHost { h ->
                EyeClient.setPulse(h, pulseOn) { ok, d ->
                    main.post { status.text = if (ok) "pulse ${if (pulseOn) "on" else "off"}" else "fail: $d" }
                }
            }
        }
        val stopBtn = ghostBtn("Stop") {
            pulseOn = false
            withHost { h ->
                EyeClient.stop(h) { ok, d ->
                    main.post { status.text = if (ok) "stopped" else "fail: $d" }
                }
            }
        }
        val splitToggle = ToggleButton(this).apply {
            textOn = "Split ON"
            textOff = "Split OFF"
            isChecked = false
            setOnCheckedChangeListener { _, checked ->
                splitMode = checked
                splitLeft = null
                status.text = if (checked) "split: tap LEFT color, then RIGHT" else "split off"
            }
        }

        val tools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(pulseBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            })
            addView(stopBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            })
            addView(splitToggle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }

        val grid = GridLayout(this).apply {
            columnCount = 3
            setPadding(0, dp(8), 0, dp(24))
        }
        for ((name, color) in colors) {
            val btn = Button(this).apply {
                text = name.uppercase()
                setTextColor(if (name == "multi" || isLight(color)) Color.BLACK else Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(14).toFloat()
                    if (name == "multi") {
                        colors = intArrayOf(
                            Color.parseColor("#FF3B3B"),
                            Color.parseColor("#FFD400"),
                            Color.parseColor("#2FD67B"),
                            Color.parseColor("#3AA0FF"),
                            Color.parseColor("#A855FF"),
                        )
                        orientation = GradientDrawable.Orientation.TL_BR
                    } else {
                        setColor(color)
                    }
                }
                setOnClickListener { onColorTap(name) }
            }
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(56)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(5), dp(5), dp(5), dp(5))
            }
            grid.addView(btn, lp)
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#070B12"))
            setPadding(dp(16), dp(20), dp(16), dp(16))
            addView(title("ISAAC REMOTE"))
            addView(hint("Same Wi‑Fi. Drag to look. Tap a color."))
            addView(status)
            addView(ipField, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8) })
            addView(row)
            addView(section("LOOK"))
            addView(joystick, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(240)).apply {
                topMargin = dp(4)
                bottomMargin = dp(8)
            })
            addView(section("TOOLS"))
            addView(tools)
            addView(section("COLORS"))
            addView(grid)
        }

        setContentView(
            ScrollView(this).apply {
                setBackgroundColor(Color.parseColor("#070B12"))
                isFillViewport = true
                addView(content)
            },
        )

        startScan()
    }

    private fun onColorTap(name: String) {
        if (splitMode && name != "multi") {
            val left = splitLeft
            if (left == null) {
                splitLeft = name
                status.text = "split left=$name — tap right color"
                return
            }
            splitLeft = null
            withHost { h ->
                EyeClient.setSplit(h, left, name) { ok, d ->
                    main.post { status.text = if (ok) "split $left|$name" else "fail: $d" }
                }
            }
            return
        }
        withHost { h ->
            EyeClient.setColor(h, name) { ok, d ->
                main.post { status.text = if (ok) "sent $name" else "fail: $d" }
            }
        }
    }

    private fun sendLook(x: Float, y: Float) {
        val h = host ?: return
        val now = SystemClock.uptimeMillis()
        val moved = abs(x - lastLookX) > 0.03f || abs(y - lastLookY) > 0.03f
        val centering = abs(x) < 0.02f && abs(y) < 0.02f
        if (!moved && !centering) return
        if (now - lastLookSent < 50L && !centering) return
        lastLookSent = now
        lastLookX = x
        lastLookY = y
        EyeClient.setLook(h, x, y)
    }

    private fun startScan() {
        if (scanning) return
        scanning = true
        status.text = "scanning Wi‑Fi for Isaac Eyes…"
        EyeClient.discover(
            timeoutMs = 4500,
            onFound = { found ->
                main.post {
                    host = found
                    ipField.setText(found.ip)
                    status.text = "linked ${found.ip}:${found.port}"
                }
            },
            onDone = {
                main.post {
                    scanning = false
                    if (host == null) status.text = "not found — type tablet IP, then Connect"
                }
            },
        )
    }

    private fun connectManual() {
        val ip = ipField.text?.toString()?.trim().orEmpty()
        if (ip.isBlank()) {
            status.text = "enter tablet IP first"
            return
        }
        val h = EyeClient.Host(ip, EyeClient.DEFAULT_HTTP_PORT)
        status.text = "pinging $ip…"
        EyeClient.ping(h) { ok ->
            main.post {
                if (ok) {
                    host = h
                    status.text = "linked $ip:${h.port}"
                } else {
                    status.text = "can't reach $ip — open Isaac Eyes on tablet"
                }
            }
        }
    }

    private fun withHost(block: (EyeClient.Host) -> Unit) {
        val h = host
        if (h == null) {
            status.text = "not linked — scan or connect first"
            return
        }
        block(h)
    }

    private fun title(t: String) = TextView(this).apply {
        text = t
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        setPadding(0, 0, 0, dp(4))
    }

    private fun hint(t: String) = TextView(this).apply {
        text = t
        setTextColor(Color.parseColor("#7A93B0"))
        setPadding(0, 0, 0, dp(12))
    }

    private fun section(t: String) = TextView(this).apply {
        text = t
        setTextColor(Color.parseColor("#6EA8DE"))
        typeface = Typeface.MONOSPACE
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setPadding(0, dp(14), 0, dp(6))
    }

    private fun ghostBtn(label: String, click: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { click() }
    }

    private fun isLight(color: Int): Boolean {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        return (r * 299 + g * 587 + b * 114) / 1000 > 160
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            v.toFloat(),
            resources.displayMetrics,
        ).toInt()
}
