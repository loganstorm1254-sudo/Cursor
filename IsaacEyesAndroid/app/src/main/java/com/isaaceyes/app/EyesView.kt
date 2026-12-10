package com.isaaceyes.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import kotlin.random.Random

class EyesView(context: Context) : View(context) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF050608.toInt() }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xB3FFFFFF.toInt()
    }
    private val lidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF050608.toInt() }

    private val leftEye = RectF()
    private val rightEye = RectF()
    private val tmp = RectF()

    private var lookX = 0f
    private var lookY = 0f
    private var blink = 0f
    private var looking = false

    private val looks = listOf(
        0f to 0f,
        -1f to 0f,
        1f to 0f,
        -0.7f to -0.5f,
        0.7f to -0.5f,
        -0.6f to 0.55f,
        0.6f to 0.55f,
        0f to -0.7f,
        0f to 0.55f,
    )

    private val glanceRunnable = object : Runnable {
        override fun run() {
            if (Random.nextFloat() < 0.22f) {
                blinkOnce {
                    postDelayed({ glance() }, 220L)
                }
            } else if (Random.nextFloat() < 0.18f) {
                blinkOnce()
            } else {
                glance()
            }
            postDelayed(this, (2800L + Random.nextLong(6500L)))
        }
    }

    private val blinkRunnable = object : Runnable {
        override fun run() {
            if (!looking && Random.nextFloat() < 0.7f) blinkOnce()
            postDelayed(this, (4200L + Random.nextLong(9000L)))
        }
    }

    init {
        setOnClickListener {
            blinkOnce { postDelayed({ glance() }, 200L) }
        }
        isClickable = true
        postDelayed(glanceRunnable, 2000L)
        postDelayed(blinkRunnable, 3500L)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(glanceRunnable)
        removeCallbacks(blinkRunnable)
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val eyeW = w * 0.22f
        val eyeH = eyeW * 0.56f
        val gap = w * 0.08f
        val cy = h * 0.48f
        val cx = w * 0.5f
        leftEye.set(cx - gap / 2f - eyeW, cy - eyeH / 2f, cx - gap / 2f, cy + eyeH / 2f)
        rightEye.set(cx + gap / 2f, cy - eyeH / 2f, cx + gap / 2f + eyeW, cy + eyeH / 2f)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val maxShiftX = leftEye.width() * 0.12f
        val maxShiftY = leftEye.height() * 0.18f
        val dx = lookX * maxShiftX
        val dy = lookY * maxShiftY

        drawEye(canvas, leftEye, dx, dy)
        drawEye(canvas, rightEye, dx, dy)
    }

    private fun drawEye(canvas: Canvas, base: RectF, dx: Float, dy: Float) {
        tmp.set(base)
        tmp.offset(dx, dy)

        eyePaint.shader = RadialGradient(
            tmp.centerX(),
            tmp.centerY() - tmp.height() * 0.08f,
            tmp.width() * 0.62f,
            intArrayOf(0xFFF7FBFF.toInt(), 0xFFE8EEF5.toInt(), 0xFFB7C4D3.toInt()),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawOval(tmp, eyePaint)
        eyePaint.shader = null

        val hi = RectF(
            tmp.left + tmp.width() * 0.18f,
            tmp.top + tmp.height() * 0.14f,
            tmp.right - tmp.width() * 0.18f,
            tmp.top + tmp.height() * 0.42f,
        )
        canvas.drawOval(hi, highlightPaint)

        if (blink > 0.01f) {
            val close = tmp.height() * blink
            canvas.drawRect(tmp.left - 2f, tmp.top - 2f, tmp.right + 2f, tmp.top + close, lidPaint)
            canvas.drawRect(tmp.left - 2f, tmp.bottom - close, tmp.right + 2f, tmp.bottom + 2f, lidPaint)
        }
    }

    private fun glance() {
        if (looking) return
        looking = true
        val (tx, ty) = looks.random()
        animateLook(tx, ty) {
            postDelayed({
                animateLook(0f, 0f) { looking = false }
            }, (700L + Random.nextLong(1600L)))
        }
    }

    private fun animateLook(tx: Float, ty: Float, end: (() -> Unit)? = null) {
        val fromX = lookX
        val fromY = lookY
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 700L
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

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            performClick()
            return true
        }
        return super.onTouchEvent(event)
    }
}
