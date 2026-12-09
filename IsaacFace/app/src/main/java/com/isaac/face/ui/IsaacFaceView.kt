package com.isaac.face.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.sin

/** Fullscreen Kaylon face — solid cyan discs, charcoal dome. No hardware. */
class IsaacFaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0E1012.toInt() }
    private val domePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val seamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x14FFFFFF
        strokeWidth = 2f
    }
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val domeRect = RectF()
    private var lookX = 0f
    private var lookY = 0f
    private var shimmer = 1f
    private var touching = false
    private var lastTouchMs = 0L

    private val shimmerAnim = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
        duration = 4000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            val t = it.animatedValue as Float
            shimmer = 0.86f + 0.14f * (0.5f + 0.5f * sin(t.toDouble()).toFloat())
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        shimmerAnim.start()
    }

    override fun onDetachedFromWindow() {
        shimmerAnim.cancel()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val size = minOf(w * 0.92f, h * 0.78f)
        val left = (w - size) / 2f
        val top = (h - size * 1.12f) / 2f
        domeRect.set(left, top, left + size, top + size * 1.12f)

        domePaint.shader = RadialGradient(
            domeRect.centerX(),
            domeRect.top + domeRect.height() * 0.18f,
            domeRect.width() * 0.85f,
            intArrayOf(0xFF3A4046.toInt(), 0xFF2A2E32.toInt(), 0xFF1A1D20.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        canvas.save()
        canvas.translate(lookX * 18f, lookY * 14f)
        canvas.rotate(lookX * 4f, domeRect.centerX(), domeRect.centerY())

        canvas.drawOval(domeRect, domePaint)
        canvas.drawLine(
            domeRect.centerX(),
            domeRect.top + domeRect.height() * 0.08f,
            domeRect.centerX(),
            domeRect.bottom - domeRect.height() * 0.18f,
            seamPaint
        )

        val eyeY = domeRect.top + domeRect.height() * 0.42f
        val eyeR = domeRect.width() * 0.11f
        val gap = domeRect.width() * 0.22f
        drawEye(canvas, domeRect.centerX() - gap, eyeY, eyeR)
        drawEye(canvas, domeRect.centerX() + gap, eyeY, eyeR)

        canvas.restore()
    }

    private fun drawEye(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        glowPaint.color = 0xA000B4FF.toInt()
        glowPaint.alpha = (90 * shimmer).toInt().coerceIn(40, 120)
        canvas.drawCircle(cx, cy, r * 1.55f, glowPaint)

        eyePaint.shader = RadialGradient(
            cx - r * 0.25f,
            cy - r * 0.3f,
            r * 1.2f,
            intArrayOf(0xFF7AD7FF.toInt(), 0xFF00A8E8.toInt(), 0xFF0077B6.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        eyePaint.alpha = (255 * shimmer).toInt().coerceIn(180, 255)
        canvas.drawCircle(cx, cy, r, eyePaint)
        eyePaint.shader = null
        eyePaint.alpha = 255
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                touching = true
                lastTouchMs = System.currentTimeMillis()
                val nx = ((event.x / width) * 2f - 1f).coerceIn(-1f, 1f)
                val ny = ((event.y / height) * 2f - 1f).coerceIn(-1f, 1f)
                lookX = nx
                lookY = ny
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touching = false
                lastTouchMs = System.currentTimeMillis()
                lookX *= 0.35f
                lookY *= 0.35f
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /** Soft idle glance so he feels alive. Skips while / just after touch. */
    fun idleGlance() {
        if (touching || System.currentTimeMillis() - lastTouchMs < 1200L) return
        val a = (System.currentTimeMillis() % 12000L) / 12000f * (Math.PI * 2)
        lookX = (sin(a) * 0.25).toFloat()
        lookY = (cos(a * 0.7) * 0.12).toFloat()
        invalidate()
    }
}
