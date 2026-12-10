package com.isaaceyes.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import kotlin.random.Random

class EyesView(context: Context) : View(context) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF050608.toInt() }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = EyeColors.map.getValue("blue")
    }
    private val lidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF050608.toInt() }

    private val leftEye = RectF()
    private val rightEye = RectF()

    private var lookX = 0f
    private var lookY = 0f
    private var blink = 0f
    private var looking = false
    private var eyeSize = 0f
    private var gap = 0f
    private var corner = 0f

    private val glanceRunnable = object : Runnable {
        override fun run() {
            if (Random.nextFloat() < 0.18f) {
                blinkOnce {
                    postDelayed({ glance() }, 220L)
                }
            } else if (Random.nextFloat() < 0.12f) {
                blinkOnce()
            } else {
                glance()
            }
            postDelayed(this, (2200L + Random.nextLong(4800L)))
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
        postDelayed(glanceRunnable, 1800L)
        postDelayed(blinkRunnable, 3500L)
    }

    fun setEyeColor(color: Int) {
        eyePaint.color = color
        blinkOnce()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(glanceRunnable)
        removeCallbacks(blinkRunnable)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        eyeSize = minOf(w, h) * 0.30f
        gap = w * 0.055f
        corner = eyeSize * 0.26f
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
        val pad = 8f
        val maxX = ((width - pairW) / 2f - pad).coerceAtLeast(0f)
        val maxY = ((height - eyeSize) / 2f - pad).coerceAtLeast(0f)
        return maxX to maxY
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        layoutEyes()
        canvas.drawRoundRect(leftEye, corner, corner, eyePaint)
        canvas.drawRoundRect(rightEye, corner, corner, eyePaint)

        if (blink > 0.01f) {
            drawLids(canvas, leftEye)
            drawLids(canvas, rightEye)
        }
    }

    private fun drawLids(canvas: Canvas, eye: RectF) {
        val close = eye.height() * blink * 0.5f
        canvas.drawRect(eye.left - 2f, eye.top - 2f, eye.right + 2f, eye.top + close, lidPaint)
        canvas.drawRect(eye.left - 2f, eye.bottom - close, eye.right + 2f, eye.bottom + 2f, lidPaint)
    }

    private fun randomLook(): Pair<Float, Float> {
        val (maxX, maxY) = maxTravel()
        if (Random.nextFloat() < 0.14f) return 0f to 0f
        return (Random.nextFloat() * 2f - 1f) * maxX to (Random.nextFloat() * 2f - 1f) * maxY
    }

    private fun glance() {
        if (looking) return
        looking = true
        val (tx, ty) = randomLook()
        animateLook(tx, ty) {
            postDelayed({
                if (Random.nextFloat() < 0.45f) {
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
