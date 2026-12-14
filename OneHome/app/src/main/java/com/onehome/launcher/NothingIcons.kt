package com.onehome.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build

object NothingIcons {
    fun circle(drawable: Drawable, sizePx: Int): Bitmap {
        val source = monochrome(drawable) ?: drawable
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF7FFFFFF.toInt() }
        canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, fill)
        val inset = (sizePx * 0.24f).toInt()
        source.setBounds(inset, inset, sizePx - inset, sizePx - inset)
        if (source === drawable) {
            source.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }
        source.draw(canvas)
        source.colorFilter = null
        return bitmap
    }

    private fun monochrome(drawable: Drawable): Drawable? {
        if (Build.VERSION.SDK_INT < 33) return null
        val adaptive = drawable as? AdaptiveIconDrawable ?: return null
        val mono = adaptive.monochrome ?: return null
        mono.setTint(0xFF1A1A1C.toInt())
        return mono
    }

    fun asDrawable(resources: android.content.res.Resources, bitmap: Bitmap): Drawable {
        return BitmapDrawable(resources, bitmap)
    }
}
