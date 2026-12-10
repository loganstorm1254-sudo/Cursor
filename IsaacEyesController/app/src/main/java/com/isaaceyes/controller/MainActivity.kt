package com.isaaceyes.controller

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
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
    private lateinit var ipField: EditText
    private var host: EyeClient.Host? = null
    private var scanning = false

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

        val connectBtn = Button(this).apply {
            text = "Connect"
            setOnClickListener { connectManual() }
        }
        val scanBtn = Button(this).apply {
            text = "Scan Wi‑Fi"
            setOnClickListener { startScan() }
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(connectBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            })
            addView(scanBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }

        val grid = GridLayout(this).apply {
            columnCount = 3
            setPadding(0, dp(16), 0, dp(24))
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
                        gradientType = GradientDrawable.LINEAR_GRADIENT
                    } else {
                        setColor(color)
                    }
                }
                setOnClickListener { sendColor(name) }
            }
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(64)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(6), dp(6), dp(6), dp(6))
            }
            grid.addView(btn, lp)
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#070B12"))
            setPadding(dp(16), dp(20), dp(16), dp(16))
            addView(
                TextView(this@MainActivity).apply {
                    text = "ISAAC REMOTE"
                    setTextColor(Color.WHITE)
                    typeface = Typeface.DEFAULT_BOLD
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                    setPadding(0, 0, 0, dp(4))
                },
            )
            addView(
                TextView(this@MainActivity).apply {
                    text = "Same Wi‑Fi as the tablet. Tap a color."
                    setTextColor(Color.parseColor("#7A93B0"))
                    setPadding(0, 0, 0, dp(12))
                },
            )
            addView(status)
            addView(ipField, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8) })
            addView(row)
            addView(grid)
        }

        setContentView(
            ScrollView(this).apply {
                setBackgroundColor(Color.parseColor("#070B12"))
                addView(content)
            },
        )

        startScan()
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
                    if (host == null) {
                        status.text = "not found — type tablet IP, then Connect"
                    }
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
        val port = EyeClient.DEFAULT_HTTP_PORT
        val h = EyeClient.Host(ip, port)
        status.text = "pinging $ip…"
        EyeClient.ping(h) { ok ->
            main.post {
                if (ok) {
                    host = h
                    status.text = "linked $ip:$port"
                } else {
                    status.text = "can't reach $ip:$port — open Isaac Eyes on tablet"
                }
            }
        }
    }

    private fun sendColor(name: String) {
        val h = host
        if (h == null) {
            status.text = "not linked — scan or connect first"
            return
        }
        status.text = "sending $name…"
        EyeClient.setColor(h, name) { ok, detail ->
            main.post {
                status.text = if (ok) {
                    "sent $name → ${h.ip}"
                } else {
                    "failed: $detail"
                }
            }
        }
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
