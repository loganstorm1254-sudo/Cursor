package com.isaaceyes.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import kotlin.random.Random

class EyesView(context: Context) : View(context) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF050608.toInt() }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xB3DCF0FF.toInt()
    }
    private val lidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF050608.toInt() }

    private val leftEye = RectF()
    private val rightEye = RectF()
    private val tmp = RectF()

    private var lookX = 0f
    private var lookY = 0f
    private var blink = 0f
    private var looking = false
    private var eyeSize = 0f
    private var gap = 0f
    private var corner = 0f

    private val glanceRunnable = object : Runnable {
        override fun run() {
            if (Random.nextFloat() < 0.2f) {
                blinkOnce {
                    postDelayed({ glance() }, 220L)
                }
            } else if (Random.nextFloat() < 0.15f) {
                blinkOnce()
            } else {
                glance()
            }
            postDelayed(this, (2400L + Random.nextLong(5200L)))
        }
    }

    private val blinkRunnable = object : Runnable {
        override fun run() {
            if (!looking && Random.nextFloat() < 0.65f) blinkOnce()
            postDelayed(this, (4800L + Random.nextLong(10000L)))
        }
    }

    init {
        isClickable = false
        postDelayed(glanceRunnable, 2000L)
        postDelayed(blinkRunnable, 3500L)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(glanceRunnable)
        removeCallbacks(blinkRunnable)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        eyeSize = minOf(w, h) * 0.18f
        gap = w * 0.07f
        corner = eyeSize * 0.28f
        layoutEyes()
    }

    private fun layoutEyes() {
        val cy = height * 0.5f + lookY
        val cx = width * 0.5f + lookX
        val halfPair = eyeSize + gap / 2f
        leftEye.set(cx - halfPair, cy - eyeSize / 2f, cx - gap / 2f, cy + eyeSize / 2f)
        rightEye.set(cx + gap / 2f, cy - eyeSize / 2f, cx + halfPair, cy + eyeSize / 2f)
    }

    private fun maxTravel(): Pair<Float, Float> {
        val pairW = eyeSize * 2f + gap
        val pad = 24f
        val maxX = ((width - pairW) / 2f - pad).coerceAtLeast(0f)
        val maxY = ((height - eyeSize) / 2f - pad).coerceAtLeast(0f)
        return maxX to maxY
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        layoutEyes()
        drawEye(canvas, leftEye)
        drawEye(canvas, rightEye)
    }

    private fun drawEye(canvas: Canvas, base: RectF) {
        tmp.set(base)
        eyePaint.shader = RadialGradient(
            tmp.centerX() - tmp.width() * 0.08f,
            tmp.centerY() - tmp.height() * 0.1f,
            tmp.width() * 0.72f,
            intArrayOf(0xFF9AD4FF.toInt(), 0xFF4DB3FF.toInt(), 0xFF1A6FBF.toInt()),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(tmp, corner, corner, eyePaint)
        eyePaint.shader = null

        val hi = RectF(
            tmp.left + tmp.width() * 0.16f,
            tmp.top + tmp.height() * 0.12f,
            tmp.right - tmp.width() * 0.16f,
            tmp.top + tmp.height() * 0.38f,
        )
        canvas.drawRoundRect(hi, corner * 0.55f, corner * 0.55f, highlightPaint)

        if (blink > 0.01f) {
            val close = tmp.height() * blink * 0.5f
            canvas.drawRect(tmp.left - 2f, tmp.top - 2f, tmp.right + 2f, tmp.top + close, lidPaint)
            canvas.drawRect(tmp.left - 2f, tmp.bottom - close, tmp.right + 2f, tmp.bottom + 2f, lidPaint)
        }
    }

    private fun randomLook(): Pair<Float, Float> {
        val (maxX, maxY) = maxTravel()
        if (Random.nextFloat() < 0.18f) return 0f to 0f
        val x = (Random.nextFloat() * 2f - 1f) * maxX
        val y = (Random.nextFloat() * 2f - 1f) * maxY
        return x to y
    }

    private fun glance() {
        if (looking) return
        looking = true
        val (tx, ty) = randomLook()
        animateLook(tx, ty) {
            postDelayed({
                if (Random.nextFloat() < 0.55f) {
                    animateLook(0f, 0f) { looking = false }
                } else {
                    looking = false
                }
            }, (900L + Random.nextLong(2200L)))
        }
    }

    private fun animateLook(tx: Float, ty: Float, end: (() -> Unit)? = null) {
        val fromX = lookX
        val fromY = lookY
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900L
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
        ValueAnimator.ofFloat(0f, 1f, 0f).apply {
            duration = 180L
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
