package com.onehome.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

class BatteryMeterView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    var percent: Int = 0
        set(value) {
            field = value.coerceIn(0, 100)
            invalidate()
        }

    private val on = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3E6B32.toInt() }
    private val off = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x553E6B32 }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val bars = 5
        val gap = width * 0.06f
        val barWidth = (width - gap * (bars - 1)) / bars
        val lit = ((percent / 100f) * bars).toInt().coerceIn(0, bars)
        for (i in 0 until bars) {
            val left = i * (barWidth + gap)
            rect.set(left, 0f, left + barWidth, height.toFloat())
            canvas.drawRoundRect(rect, 6f, 6f, if (i < lit || (percent > 0 && i == 0 && lit == 0)) on else off)
        }
    }
}
