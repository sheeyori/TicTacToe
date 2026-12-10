package com.example.ohae.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.ohae.R

/** Decorative vector drawing that remains sharp at every screen density. */
class GameEmblemView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        canvas.save()
        canvas.translate((width - size) / 2, (height - size) / 2)
        canvas.scale(size / 120, size / 120)
        paint.color = ContextCompat.getColor(context, R.color.primary)
        paint.strokeWidth = 3f
        paint.alpha = 70
        for (v in listOf(42f, 78f)) {
            canvas.drawLine(v, 8f, v, 112f, paint)
            canvas.drawLine(8f, v, 112f, v, paint)
        }
        paint.alpha = 255
        paint.strokeWidth = 5f
        for ((x, y) in listOf(24f to 24f, 60f to 60f, 96f to 96f)) {
            canvas.drawLine(x - 8, y - 8, x + 8, y + 8, paint)
            canvas.drawLine(x - 8, y + 8, x + 8, y - 8, paint)
        }
        paint.color = ContextCompat.getColor(context, R.color.secondary)
        canvas.drawCircle(96f, 24f, 10f, paint)
        canvas.drawCircle(24f, 96f, 10f, paint)
        canvas.restore()
    }
}
