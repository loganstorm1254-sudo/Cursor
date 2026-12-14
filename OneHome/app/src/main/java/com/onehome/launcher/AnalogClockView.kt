package com.onehome.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class AnalogClockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2A2A2E.toInt()
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
    }
    private val hand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1A1A1C.toInt()
        strokeWidth = 8f
        strokeCap = Paint.Cap.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1A1A1C.toInt() }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = min(cx, cy) - 8f
        for (i in 0 until 12) {
            val angle = Math.toRadians((i * 30 - 90).toDouble())
            val inner = radius * 0.72f
            val outer = radius * 0.92f
            canvas.drawLine(
                cx + cos(angle).toFloat() * inner,
                cy + sin(angle).toFloat() * inner,
                cx + cos(angle).toFloat() * outer,
                cy + sin(angle).toFloat() * outer,
                tick,
            )
        }
        val now = Calendar.getInstance()
        val minutes = now.get(Calendar.MINUTE) + now.get(Calendar.SECOND) / 60f
        val hours = (now.get(Calendar.HOUR) + minutes / 60f)
        drawHand(canvas, cx, cy, hours * 30f, radius * 0.42f, 9f)
        drawHand(canvas, cx, cy, minutes * 6f, radius * 0.62f, 6f)
        canvas.drawCircle(cx, cy, 5f, dot)
        canvas.drawCircle(cx, cy + radius * 0.78f, 3.5f, dot)
        postInvalidateDelayed(1_000)
    }

    private fun drawHand(canvas: Canvas, cx: Float, cy: Float, degrees: Float, length: Float, width: Float) {
        val angle = Math.toRadians((degrees - 90).toDouble())
        hand.strokeWidth = width
        canvas.drawLine(
            cx,
            cy,
            cx + cos(angle).toFloat() * length,
            cy + sin(angle).toFloat() * length,
            hand,
        )
    }
}
