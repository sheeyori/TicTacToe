package com.example.ohae.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import androidx.core.content.ContextCompat
import com.example.ohae.R
import com.google.android.material.button.MaterialButton

/** Scalable game marks; their appearance does not depend on the text font. */
class GameCellButton @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    MaterialButton(context, attrs, com.google.android.material.R.attr.materialButtonOutlinedStyle) {

    var mark: Char = '_'
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (mark == '_') return
        val side = minOf(width, height) * 0.75f
        val stroke = side * 0.10f
        val radius = (side - stroke) / 2f
        val centerX = width / 2f
        val centerY = height / 2f
        markPaint.strokeWidth = stroke
        markPaint.color = ContextCompat.getColor(context, if (mark == 'O') R.color.secondary else R.color.primary)
        if (mark == 'O') {
            canvas.drawCircle(centerX, centerY, radius, markPaint)
        } else {
            canvas.drawLine(centerX - radius, centerY - radius, centerX + radius, centerY + radius, markPaint)
            canvas.drawLine(centerX - radius, centerY + radius, centerX + radius, centerY - radius, markPaint)
        }
    }
}
