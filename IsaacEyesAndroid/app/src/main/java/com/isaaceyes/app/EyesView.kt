package com.isaaceyes.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import kotlin.math.sin
import kotlin.random.Random

class EyesView(context: Context) : View(context) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF050608.toInt() }
    private val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF050608.toInt() }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF3AA0FF.toInt()
    }

    private val leftEye = RectF()
    private val rightEye = RectF()

    private var leftColor = EyeColors.map.getValue("blue")
    private var rightColor = EyeColors.map.getValue("blue")

    private var lookX = 0f
    private var lookY = 0f
    private var blink = 0f
    private var looking = false
    private var eyeSize = 0f
    private var gap = 0f
    private var corner = 0f

    private var dotAlpha = 0.35f
    private var heardUntil = 0L

    private var rainbow = false
    private var rainbowHue = 200f
    private var pulseOn = false
    private var pulsePhase = 0f
    private var pulseScale = 1f

    private var bootOpen = 0f
    private var booting = true

    private var remoteLook = false
    private var remoteLookUntil = 0L

    private var mood = "idle_mood"
    private var scene = "idle"

    private var dim = 1f
    private var lastInteractAt = System.currentTimeMillis()
    private val nightDimAfterMs = 45_000L

    private var lidRest = 0f
    private var glanceRange = 1f
    private var blinkChance = 0.65f
    private var glanceMinMs = 2200L
    private var glanceSpanMs = 4800L
    private var blinkMinMs = 4800L
    private var blinkSpanMs = 10000L
    private var glanceHoldMin = 900L
    private var glanceHoldSpan = 2200L
    private var lookAnimMs = 900L

    private val glanceRunnable = object : Runnable {
        override fun run() {
            if (!booting && !remoteLookActive()) {
                if (Random.nextFloat() < 0.18f) {
                    blinkOnce {
                        postDelayed({ glance() }, 220L)
                    }
                } else if (Random.nextFloat() < 0.12f) {
                    blinkOnce()
                } else {
                    glance()
                }
            }
            postDelayed(this, glanceMinMs + Random.nextLong(glanceSpanMs.coerceAtLeast(1L)))
        }
    }

    private val blinkRunnable = object : Runnable {
        override fun run() {
            if (!booting && !looking && !remoteLookActive() && Random.nextFloat() < blinkChance) {
                blinkOnce()
            }
            postDelayed(this, blinkMinMs + Random.nextLong(blinkSpanMs.coerceAtLeast(1L)))
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val targetDot = if (now < heardUntil) 1f else 0.35f
            dotAlpha += (targetDot - dotAlpha) * 0.25f

            if (rainbow) {
                rainbowHue = (rainbowHue + 2.4f) % 360f
                leftColor = Color.HSVToColor(floatArrayOf(rainbowHue, 0.85f, 1f))
                rightColor = Color.HSVToColor(floatArrayOf((rainbowHue + 40f) % 360f, 0.85f, 1f))
            }

            if (pulseOn) {
                pulsePhase += 0.18f
                pulseScale = 1f + 0.07f * sin(pulsePhase.toDouble()).toFloat()
            } else {
                pulseScale += (1f - pulseScale) * 0.2f
            }

            val wantDim = if (now - lastInteractAt > nightDimAfterMs) 0.38f else 1f
            dim += (wantDim - dim) * 0.04f

            if (remoteLook && now > remoteLookUntil) {
                remoteLook = false
            }

            invalidate()
            postDelayed(this, 33L)
        }
    }

    init {
        isClickable = false
        applyScene("idle")
        lidRest = 0f
        postDelayed(glanceRunnable, 2200L)
        postDelayed(blinkRunnable, 4000L)
        post(tick)
        post { playBoot() }
    }

    fun setListening(active: Boolean) {
        if (System.currentTimeMillis() >= heardUntil) {
            dotAlpha = if (active) 0.35f else 0f
            invalidate()
        }
    }

    fun markHeard() {
        heardUntil = System.currentTimeMillis() + 1600L
        lastInteractAt = System.currentTimeMillis()
        dim = 1f
        dotAlpha = 1f
        invalidate()
    }

    fun apply(action: EyeAction) {
        lastInteractAt = System.currentTimeMillis()
        dim = 1f
        when (action) {
            is EyeAction.ColorBoth -> setColors(action.name, action.name)
            is EyeAction.ColorSplit -> setColors(action.left, action.right)
            is EyeAction.Mood -> applyMood(action.name)
            is EyeAction.Scene -> applyScene(action.name)
            is EyeAction.Look -> {
                setRemoteLook(action.x, action.y)
                return // no heard-dot spam while dragging
            }
            is EyeAction.Pulse -> {
                pulseOn = action.on
                if (action.on) blinkOnce()
            }
            EyeAction.Stop -> stopExtras()
        }
        markHeard()
    }

    private fun stopExtras() {
        rainbow = false
        pulseOn = false
        remoteLook = false
        blinkOnce()
    }

    private fun setColors(leftName: String, rightName: String) {
        if (leftName == "multi" || rightName == "multi") {
            rainbow = true
        } else {
            rainbow = false
            leftColor = EyeColors.map[leftName] ?: return
            rightColor = EyeColors.map[rightName] ?: leftColor
        }
        blinkOnce()
        invalidate()
    }

    fun applyMood(name: String) {
        mood = name
        when (name) {
            "angry" -> {
                lidRest = 0.28f
                glanceRange = 1.15f
                blinkChance = 0.35f
                lookAnimMs = 420L
            }
            "happy" -> {
                lidRest = 0.04f
                glanceRange = 1f
                blinkChance = 0.8f
                lookAnimMs = 700L
            }
            "sleepy" -> {
                lidRest = 0.42f
                glanceRange = 0.45f
                blinkChance = 0.95f
                lookAnimMs = 1400L
            }
            else -> {
                lidRest = 0f
                glanceRange = 1f
                blinkChance = 0.65f
                lookAnimMs = 900L
            }
        }
        blinkOnce()
        invalidate()
    }

    fun applyScene(name: String) {
        scene = name
        when (name) {
            "alert" -> {
                glanceMinMs = 700L
                glanceSpanMs = 900L
                blinkMinMs = 2200L
                blinkSpanMs = 2800L
                glanceHoldMin = 180L
                glanceHoldSpan = 420L
                glanceRange = maxOf(glanceRange, 1.2f)
                lookAnimMs = minOf(lookAnimMs, 380L)
            }
            "scan" -> {
                glanceMinMs = 1100L
                glanceSpanMs = 1600L
                blinkMinMs = 3500L
                blinkSpanMs = 5000L
                glanceHoldMin = 500L
                glanceHoldSpan = 900L
                glanceRange = maxOf(glanceRange, 1.05f)
                lookAnimMs = 650L
            }
            else -> {
                glanceMinMs = 2200L
                glanceSpanMs = 4800L
                blinkMinMs = 4800L
                blinkSpanMs = 10000L
                glanceHoldMin = 900L
                glanceHoldSpan = 2200L
            }
        }
        blinkOnce()
    }

    fun setRemoteLook(nx: Float, ny: Float) {
        // Snap immediately — animating every joystick packet felt janky.
        remoteLook = true
        remoteLookUntil = System.currentTimeMillis() + 1200L
        looking = false
        val (maxX, maxY) = maxTravel()
        lookX = nx.coerceIn(-1f, 1f) * maxX * glanceRange
        lookY = ny.coerceIn(-1f, 1f) * maxY * glanceRange
        lastInteractAt = System.currentTimeMillis()
        dim = 1f
        invalidate()
    }

    fun playBoot() {
        booting = true
        bootOpen = 0f
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1600L
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { a ->
                bootOpen = a.animatedValue as Float
                invalidate()
            }
            doOnEnd {
                booting = false
                bootOpen = 1f
                blinkOnce()
            }
            start()
        }
    }

    private fun remoteLookActive(): Boolean =
        remoteLook && System.currentTimeMillis() <= remoteLookUntil

    override fun onDetachedFromWindow() {
        removeCallbacks(glanceRunnable)
        removeCallbacks(blinkRunnable)
        removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        eyeSize = minOf(w, h) * 0.30f
        gap = w * 0.055f
        corner = eyeSize * 0.26f
        layoutEyes()
    }

    private fun layoutEyes() {
        val size = eyeSize * pulseScale
        val cy = height * 0.5f + lookY
        val cx = width * 0.5f + lookX
        val halfPair = size + gap / 2f
        leftEye.set(cx - halfPair, cy - size / 2f, cx - gap / 2f, cy + size / 2f)
        rightEye.set(cx + gap / 2f, cy - size / 2f, cx + halfPair, cy + size / 2f)
    }

    private fun maxTravel(): Pair<Float, Float> {
        val pairW = eyeSize * 2f + gap
        val pad = 8f
        val maxX = ((width - pairW) / 2f - pad).coerceAtLeast(0f)
        val maxY = ((height - eyeSize) / 2f - pad).coerceAtLeast(0f)
        return maxX to maxY
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        layoutEyes()

        leftPaint.color = scaleRgb(leftColor, dim)
        rightPaint.color = scaleRgb(rightColor, dim)
        canvas.drawRoundRect(leftEye, corner, corner, leftPaint)
        canvas.drawRoundRect(rightEye, corner, corner, rightPaint)

        val lidAmt = (blink * 0.5f + lidRest * 0.5f).coerceIn(0f, 0.55f)
        val bootLid = if (booting || bootOpen < 0.999f) (1f - bootOpen) * 0.5f else 0f
        val closeFrac = (lidAmt + bootLid).coerceIn(0f, 0.55f)
        if (closeFrac > 0.01f) {
            drawLids(canvas, leftEye, closeFrac)
            drawLids(canvas, rightEye, closeFrac)
        }

        val density = resources.displayMetrics.density
        val r = 7f * density
        val cx = width - 12f * density - r
        val cy = 12f * density + r
        dotPaint.alpha = (dotAlpha.coerceIn(0f, 1f) * 255f * dim).toInt()
        canvas.drawCircle(cx, cy, r, dotPaint)
    }

    private fun scaleRgb(color: Int, factor: Float): Int {
        val f = factor.coerceIn(0.2f, 1f)
        return Color.rgb(
            (Color.red(color) * f).toInt().coerceIn(0, 255),
            (Color.green(color) * f).toInt().coerceIn(0, 255),
            (Color.blue(color) * f).toInt().coerceIn(0, 255),
        )
    }

    private fun drawLids(canvas: Canvas, eye: RectF, closeFrac: Float) {
        val close = eye.height() * closeFrac
        canvas.drawRect(eye.left - 2f, eye.top - 2f, eye.right + 2f, eye.top + close, lidPaint)
        canvas.drawRect(eye.left - 2f, eye.bottom - close, eye.right + 2f, eye.bottom + 2f, lidPaint)
    }

    private fun randomLook(): Pair<Float, Float> {
        val (maxX, maxY) = maxTravel()
        val rx = maxX * glanceRange
        val ry = maxY * glanceRange
        if (Random.nextFloat() < 0.14f) return 0f to 0f
        return (Random.nextFloat() * 2f - 1f) * rx to (Random.nextFloat() * 2f - 1f) * ry
    }

    private fun glance() {
        if (looking || remoteLookActive() || booting) return
        looking = true
        val (tx, ty) = randomLook()
        animateLook(tx, ty) {
            postDelayed({
                if (Random.nextFloat() < 0.45f) {
                    animateLook(0f, 0f) { looking = false }
                } else {
                    looking = false
                }
            }, glanceHoldMin + Random.nextLong(glanceHoldSpan.coerceAtLeast(1L)))
        }
    }

    private fun animateLook(tx: Float, ty: Float, end: (() -> Unit)? = null) {
        val fromX = lookX
        val fromY = lookY
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = lookAnimMs
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { a ->
                val t = a.animatedValue as Float
                lookX = fromX + (tx - fromX) * t
                lookY = fromY + (ty - fromY) * t
                invalidate()
            }
            doOnEnd(end)
            start()
        }
    }

    private fun blinkOnce(end: (() -> Unit)? = null) {
        val dur = when (mood) {
            "sleepy" -> 320L
            "angry" -> 120L
            else -> 180L
        }
        ValueAnimator.ofFloat(0f, 1f, 0f).apply {
            duration = dur
            addUpdateListener { a ->
                blink = a.animatedValue as Float
                invalidate()
            }
            doOnEnd(end)
            start()
        }
    }

    private fun ValueAnimator.doOnEnd(end: (() -> Unit)?) {
        if (end == null) return
        addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                end()
            }
        })
    }
}
