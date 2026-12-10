package com.isaaceyes.controller

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.min

class JoystickView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    var onMove: ((x: Float, y: Float) -> Unit)? = null

    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF152033.toInt()
        style = Paint.Style.FILL
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF3AA0FF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF3AA0FF.toInt()
        style = Paint.Style.FILL
    }

    private var knobX = 0f
    private var knobY = 0f
    private var radius = 1f
    private var tracking = false

    init {
        // Keep the pad from fighting ScrollView.
        isClickable = true
        isFocusable = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        radius = min(w, h) * 0.40f
        knobX = w / 2f
        knobY = h / 2f
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        canvas.drawCircle(cx, cy, radius, basePaint)
        canvas.drawCircle(cx, cy, radius, ringPaint)
        canvas.drawCircle(knobX, knobY, radius * 0.30f, knobPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val cx = width / 2f
        val cy = height / 2f
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracking = true
                parent?.requestDisallowInterceptTouchEvent(true)
                moveKnob(event.x, event.y, cx, cy)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                moveKnob(event.x, event.y, cx, cy)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tracking = false
                parent?.requestDisallowInterceptTouchEvent(false)
                knobX = cx
                knobY = cy
                onMove?.invoke(0f, 0f)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun moveKnob(x: Float, y: Float, cx: Float, cy: Float) {
        var dx = x - cx
        var dy = y - cy
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (dist > radius && dist > 0.001f) {
            dx = dx / dist * radius
            dy = dy / dist * radius
        }
        knobX = cx + dx
        knobY = cy + dy
        val nx = if (radius > 0f) (dx / radius).coerceIn(-1f, 1f) else 0f
        val ny = if (radius > 0f) (dy / radius).coerceIn(-1f, 1f) else 0f
        onMove?.invoke(nx, ny)
        invalidate()
    }
}
