package com.isaaceyes.controller

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var splitStatus: TextView
    private lateinit var ipField: EditText
    private var host: EyeClient.Host? = null
    private var listeningBeacons = false
    private var pulseOn = false

    private var paintTarget: PaintTarget = PaintTarget.BOTH
    private var leftColor = "blue"
    private var rightColor = "blue"
    private var missPings = 0

    private enum class PaintTarget { BOTH, LEFT, RIGHT }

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

    private val keepAlive = object : Runnable {
        override fun run() {
            val h = host
            if (h != null) {
                EyeClient.ping(h) { ok ->
                    main.post {
                        if (ok) {
                            missPings = 0
                            if (!status.text.toString().startsWith("linked")) {
                                status.text = "linked ${h.ip}:${h.port}"
                            }
                        } else {
                            missPings += 1
                            if (missPings >= 2) {
                                status.text = "connection weak — still trying ${h.ip}"
                            }
                        }
                    }
                }
            }
            main.postDelayed(this, 2500L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        status = TextView(this).apply {
            setTextColor(Color.parseColor("#A8C7E7"))
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            text = "looking for Isaac Eyes…"
        }

        splitStatus = TextView(this).apply {
            setTextColor(Color.parseColor("#8FB4D8"))
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            text = "paint: BOTH eyes"
            setPadding(0, dp(4), 0, dp(4))
        }

        ipField = EditText(this).apply {
            hint = "tablet IP"
            setHintTextColor(Color.parseColor("#557799"))
            setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_TEXT
            setBackgroundColor(Color.parseColor("#152033"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setSingleLine()
        }

        val connectBtn = ghostBtn("Connect") { connectManual() }
        val scanBtn = ghostBtn("Scan") { startScan() }
        val linkRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(connectBtn, weightLp(1f, end = 8))
            addView(scanBtn, weightLp(1f))
        }

        val bothBtn = ghostBtn("Both") { setPaintTarget(PaintTarget.BOTH) }
        val leftBtn = ghostBtn("Left") { setPaintTarget(PaintTarget.LEFT) }
        val rightBtn = ghostBtn("Right") { setPaintTarget(PaintTarget.RIGHT) }
        val applySplitBtn = ghostBtn("Send L|R") { sendCurrentSplit() }

        val paintRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(bothBtn, weightLp(1f, end = 6))
            addView(leftBtn, weightLp(1f, end = 6))
            addView(rightBtn, weightLp(1f, end = 6))
            addView(applySplitBtn, weightLp(1.2f))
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
        val tools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(pulseBtn, weightLp(1f, end = 6))
            addView(stopBtn, weightLp(1f))
        }

        val grid = GridLayout(this).apply {
            columnCount = 3
            setPadding(0, dp(4), 0, dp(20))
        }
        for ((name, color) in colors) {
            val btn = Button(this).apply {
                text = name.uppercase()
                setTextColor(if (name == "multi" || isLight(color)) Color.BLACK else Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(12).toFloat()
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
            grid.addView(
                btn,
                GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(52)
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(4), dp(4), dp(4), dp(4))
                },
            )
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            addView(title("ISAAC REMOTE"))
            addView(hint("Keep Eyes open on the tablet · same Wi‑Fi"))
            addView(status)
            addView(ipField, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8); bottomMargin = dp(8) })
            addView(linkRow)
            addView(section("PAINT"))
            addView(paintRow)
            addView(splitStatus)
            addView(tools, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) })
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

        refreshSplitLabel()
        startBeaconListen()
        status.text = "scanning Wi‑Fi…"
        main.post(keepAlive)
    }

    override fun onDestroy() {
        listeningBeacons = false
        main.removeCallbacks(keepAlive)
        super.onDestroy()
    }

    private fun setPaintTarget(target: PaintTarget) {
        paintTarget = target
        refreshSplitLabel()
    }

    private fun refreshSplitLabel() {
        splitStatus.text = when (paintTarget) {
            PaintTarget.BOTH -> "paint: BOTH · L=$leftColor R=$rightColor"
            PaintTarget.LEFT -> "paint: LEFT next · L=$leftColor R=$rightColor"
            PaintTarget.RIGHT -> "paint: RIGHT next · L=$leftColor R=$rightColor"
        }
    }

    private fun onColorTap(name: String) {
        when (paintTarget) {
            PaintTarget.BOTH -> {
                if (name != "multi") {
                    leftColor = name
                    rightColor = name
                }
                refreshSplitLabel()
                withHost { h ->
                    EyeClient.setColor(h, name) { ok, d ->
                        main.post { status.text = if (ok) "sent $name" else "fail: $d" }
                    }
                }
            }
            PaintTarget.LEFT -> {
                if (name == "multi") {
                    status.text = "multi is both-eyes only"
                    return
                }
                leftColor = name
                refreshSplitLabel()
                sendCurrentSplit()
            }
            PaintTarget.RIGHT -> {
                if (name == "multi") {
                    status.text = "multi is both-eyes only"
                    return
                }
                rightColor = name
                refreshSplitLabel()
                sendCurrentSplit()
            }
        }
    }

    private fun sendCurrentSplit() {
        withHost { h ->
            EyeClient.setSplit(h, leftColor, rightColor) { ok, d ->
                main.post {
                    status.text = if (ok) "split $leftColor | $rightColor" else "fail: $d"
                }
            }
        }
    }

    private fun linkHost(found: EyeClient.Host) {
        host = found
        missPings = 0
        ipField.setText(found.ip)
        status.text = "linked ${found.ip}:${found.port}"
    }

    private fun startBeaconListen() {
        if (listeningBeacons) return
        listeningBeacons = true
        EyeClient.listenBeacons(
            running = { listeningBeacons },
            onFound = { found ->
                main.post {
                    val current = host
                    if (current == null || current.ip != found.ip || current.port != found.port) {
                        linkHost(found)
                    }
                }
            },
        )
        main.postDelayed({
            if (host == null) {
                status.text = "not found yet — type tablet IP, then Connect"
            }
        }, 5000L)
    }

    private fun startScan() {
        status.text = "scanning Wi‑Fi…"
        main.postDelayed({
            if (host == null) {
                status.text = "not found — type tablet IP, then Connect"
            }
        }, 4000L)
    }

    private fun connectManual() {
        val ip = ipField.text?.toString()?.trim().orEmpty()
        if (ip.isBlank()) {
            status.text = "enter tablet IP first"
            return
        }
        val h = EyeClient.Host(ip)
        status.text = "pinging $ip…"
        EyeClient.ping(h) { ok ->
            main.post {
                if (ok) linkHost(h)
                else status.text = "can't reach $ip — open Isaac Eyes on tablet"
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
    }

    private fun hint(t: String) = TextView(this).apply {
        text = t
        setTextColor(Color.parseColor("#7A93B0"))
        setPadding(0, 0, 0, dp(8))
    }

    private fun section(t: String) = TextView(this).apply {
        text = t
        setTextColor(Color.parseColor("#6EA8DE"))
        typeface = Typeface.MONOSPACE
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setPadding(0, dp(10), 0, dp(4))
    }

    private fun ghostBtn(label: String, click: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { click() }
    }

    private fun weightLp(weight: Float, end: Int = 0) =
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight).apply {
            if (end > 0) marginEnd = dp(end)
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
