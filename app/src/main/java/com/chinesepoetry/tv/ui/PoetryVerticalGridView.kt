package com.chinesepoetry.tv.ui

import android.content.Context
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.animation.DecelerateInterpolator
import androidx.leanback.widget.BaseGridView
import androidx.leanback.widget.GridLayoutManager
import androidx.leanback.widget.VerticalGridView
import kotlin.math.abs

class PoetryVerticalGridView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : VerticalGridView(context, attrs) {
    private var held = false
    var lastNavigationUptime=0L
        private set

    init {
        setNumColumns(1)
        windowAlignment = WINDOW_ALIGN_BOTH_EDGE
        windowAlignmentOffset = 0
        windowAlignmentOffsetPercent = 50f
        itemAlignmentOffset = 0
        itemAlignmentOffsetPercent = 50f
        (layoutManager as GridLayoutManager).setFocusOutAllowed(true, false)
        setSmoothScrollMaxPendingMoves(3)
        setItemViewCacheSize(4)
        itemAnimator = null
        clipChildren = false; clipToPadding = false
        setPadding(0, context.dp(8), 0, context.dp(28))
        val easing = DecelerateInterpolator()
        setSmoothScrollByBehavior(object : BaseGridView.SmoothScrollByBehavior {
            override fun configSmoothScrollByInterpolator(dx: Int, dy: Int) = easing
            override fun configSmoothScrollByDuration(dx: Int, dy: Int): Int {
                val distance = (abs(dx) + abs(dy)) / resources.displayMetrics.density
                return if (held) (90 + distance * .3f).toInt().coerceIn(120, 220)
                    else (130 + distance * .45f).toInt().coerceIn(180, 320)
            }
        })
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if(event.action==KeyEvent.ACTION_DOWN) lastNavigationUptime=android.os.SystemClock.uptimeMillis()
        if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            held = event.action == KeyEvent.ACTION_DOWN && event.repeatCount > 0
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) held = false
    }
}
