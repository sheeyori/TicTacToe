package com.example.ohae.ui

import android.content.Context
import android.util.AttributeSet
import android.view.ViewGroup
import android.widget.TextView
import com.google.android.material.textview.MaterialTextView

/** Reserves the tallest status at the current width and font before laying out the board. */
class GameStatusView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    MaterialTextView(context, attrs) {

    var statusLabels: List<Int> = emptyList()
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (statusLabels.isEmpty() || measuredWidth <= 0) return
        // Measure with TextView itself: font padding and line rounding can differ
        // from a raw StaticLayout, especially with large accessibility fonts.
        val probe = TextView(context).apply {
            layoutParams = ViewGroup.LayoutParams(this@GameStatusView.measuredWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
            textMetricsParams = this@GameStatusView.textMetricsParams
            includeFontPadding = this@GameStatusView.includeFontPadding
            setLineSpacing(this@GameStatusView.lineSpacingExtra, this@GameStatusView.lineSpacingMultiplier)
            isFallbackLineSpacing = this@GameStatusView.isFallbackLineSpacing
            textDirection = this@GameStatusView.textDirection
            textAlignment = this@GameStatusView.textAlignment
            setPadding(this@GameStatusView.compoundPaddingLeft, this@GameStatusView.compoundPaddingTop, this@GameStatusView.compoundPaddingRight, this@GameStatusView.compoundPaddingBottom)
        }
        val probeWidth = MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY)
        val probeHeight = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        val statusHeight = statusLabels.maxOf { label ->
            probe.setText(label)
            probe.measure(probeWidth, probeHeight)
            probe.measuredHeight
        }
        setMeasuredDimension(measuredWidthAndState,
            resolveSizeAndState(maxOf(measuredHeight, statusHeight), heightMeasureSpec, 0))
    }
}