package com.chinesepoetry.tv.ui

import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent
import android.view.animation.DecelerateInterpolator
import androidx.leanback.widget.BaseGridView
import androidx.leanback.widget.HorizontalGridView
import androidx.leanback.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs

class PoetryHorizontalGridView(context: Context) : HorizontalGridView(context) {
    var suppressScale = false
        private set
    private var heldKey: Int? = null
    private var lastDown = 0L
    private var rapid = false
    private val restoreScale = Runnable {
        if (heldKey == null && scrollState == SCROLL_STATE_IDLE && suppressScale) {
            suppressScale = false
            findFocus()?.let(::findContainingItemView)?.updatePoetryFocus()
        }
    }

    init {
        setNumRows(1)
        windowAlignment = WINDOW_ALIGN_BOTH_EDGE
        windowAlignmentOffsetPercent = 50f
        itemAlignmentOffsetPercent = 50f
        itemAlignmentOffset = 0
        (layoutManager as GridLayoutManager).setFocusOutAllowed(false, false)
        windowAlignmentOffset = 0
        setSmoothScrollMaxPendingMoves(3)
        setHorizontalSpacing(context.pt(21))
        itemAnimator = null
        setHasFixedSize(true)
        setItemViewCacheSize(8)
        recycledViewPool.setMaxRecycledViews(0, 16)
        clipChildren = false; clipToPadding = false
        val easing = DecelerateInterpolator()
        setSmoothScrollByBehavior(object : BaseGridView.SmoothScrollByBehavior {
            override fun configSmoothScrollByInterpolator(dx: Int, dy: Int) = easing
            override fun configSmoothScrollByDuration(dx: Int, dy: Int): Int {
                val distance = (abs(dx) + abs(dy)) / context.ptFloat(1)
                return when {
                    heldKey != null -> (70 + distance * .2f).toInt().coerceIn(100, 180)
                    rapid -> (90 + distance * (0.4f / 1.5f)).toInt().coerceIn(130, 230)
                    else -> (110 + distance * (0.55f / 1.5f)).toInt().coerceIn(160, 300)
                }
            }
        })
        addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == SCROLL_STATE_IDLE && heldKey == null) postOnAnimation(restoreScale)
            }
        })
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(restoreScale)
        heldKey = null; suppressScale = false
        super.onDetachedFromWindow()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) {
            heldKey = null; suppressScale = false
            removeCallbacks(restoreScale)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                val now = SystemClock.uptimeMillis()
                rapid = now - lastDown < 400L
                lastDown = now
                removeCallbacks(restoreScale)
                if (event.repeatCount == 0 && heldKey != event.keyCode) heldKey = null
                if (event.repeatCount > 0) {
                    heldKey = event.keyCode
                    if (!suppressScale) {
                        suppressScale = true
                        for (i in 0 until childCount) getChildAt(i).updatePoetryFocus(animate = false)
                    }
                }
            } else if (event.action == KeyEvent.ACTION_UP && (heldKey == null || heldKey == event.keyCode)) {
                heldKey = null
                postOnAnimation(restoreScale)
            }
        } else if (event.action == KeyEvent.ACTION_DOWN) {
            heldKey = null; suppressScale = false
            removeCallbacks(restoreScale)
        }
        return super.dispatchKeyEvent(event)
    }
}
