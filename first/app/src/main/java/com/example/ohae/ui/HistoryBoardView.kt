package com.example.ohae.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.ohae.R
import com.example.ohae.domain.GameEngine

/** A read-only snapshot: the same proportions and colours as the playable board. */
class HistoryBoardView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var board: String = GameEngine.EMPTY_BOARD
        set(value) {
            GameEngine.boardSize(value)
            field = value
            contentDescription = context.getString(R.string.board_description,
                value.mapIndexed { index, mark -> context.getString(when (mark) {
                    'X' -> R.string.cell_x
                    'O' -> R.string.cell_o
                    else -> R.string.cell_empty
                }, index + 1) }.joinToString(". "))
            invalidate()
        }
    var winLength: Int? = null
        set(value) { field = value; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val side = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(resolveSize(side, widthMeasureSpec), resolveSize(side, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = GameEngine.boardSize(board)
        val gap = resources.displayMetrics.density * if (size == 5) 2f else 4f
        val cell = minOf(width, height).toFloat() / size
        val winning = GameEngine.winningCells(board, winLength ?: GameEngine.winLength(size))
        board.forEachIndexed { index, mark ->
            val left = index % size * cell + gap
            val top = index / size * cell + gap
            val right = left + cell - gap * 2
            val bottom = top + cell - gap * 2
            paint.style = Paint.Style.FILL
            paint.color = ContextCompat.getColor(context, when {
                index !in winning -> R.color.tile
                mark == 'X' -> R.color.primary_container
                else -> R.color.secondary_container
            })
            canvas.drawRoundRect(left, top, right, bottom, gap * 4, gap * 4, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = resources.displayMetrics.density
            paint.color = ContextCompat.getColor(context, R.color.outline)
            canvas.drawRoundRect(left, top, right, bottom, gap * 4, gap * 4, paint)
            if (mark != '_') {
                val side = (right - left) * 0.75f
                val stroke = side * 0.10f
                val radius = (side - stroke) / 2
                val x = (left + right) / 2
                val y = (top + bottom) / 2
                paint.strokeWidth = stroke
                paint.strokeCap = Paint.Cap.ROUND
                paint.color = ContextCompat.getColor(context, if (mark == 'X') R.color.primary else R.color.secondary)
                if (mark == 'O') canvas.drawCircle(x, y, radius, paint)
                else {
                    canvas.drawLine(x - radius, y - radius, x + radius, y + radius, paint)
                    canvas.drawLine(x - radius, y + radius, x + radius, y - radius, paint)
                }
            }
        }
    }
}
