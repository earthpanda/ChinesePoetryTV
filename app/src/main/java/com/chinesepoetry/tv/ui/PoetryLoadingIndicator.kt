package com.chinesepoetry.tv.ui

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView

/** Nonmodal loading ornament. Hidden pages stop animating and short requests never flash. */
class PoetryLoadingIndicator(context: Context, compact: Boolean = false) : FrameLayout(context) {
    private var requested=false
    private val icon=ImageView(context).apply {
        setImageDrawable(InkRing())
        importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val spinner=ObjectAnimator.ofFloat(icon,View.ROTATION,0f,360f).apply {
        duration=1100
        interpolator=LinearInterpolator()
        repeatCount=ValueAnimator.INFINITE
    }
    private val reveal=Runnable { if(requested) { visibility=VISIBLE; updateAnimation() } }

    init {
        visibility=GONE
        isFocusable=false; isClickable=false
        descendantFocusability=FOCUS_BLOCK_DESCENDANTS
        contentDescription="加载中"
        val card=FrameLayout(context)
        if(!compact) card.background=GradientDrawable().apply {
            setColor(Color.rgb(251,248,240))
            cornerRadius=context.pt(21).toFloat()
            setStroke(context.pt(1.5),Color.rgb(221,204,174))
        }
        val size=context.pt(if(compact) 60 else 132)
        card.addView(icon,LayoutParams(context.pt(48),context.pt(48),Gravity.CENTER))
        addView(card,LayoutParams(size,size,Gravity.CENTER))
    }

    fun setLoading(loading: Boolean) {
        if(requested==loading) return
        requested=loading
        removeCallbacks(reveal)
        if(loading) postDelayed(reveal,120) else {
            visibility=GONE
            updateAnimation()
        }
    }

    private fun updateAnimation() {
        if(requested && isAttachedToWindow && isShown && windowVisibility==VISIBLE) {
            if(!spinner.isStarted) spinner.start()
        } else {
            spinner.cancel()
            icon.rotation=0f
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if(requested) postDelayed(reveal,120)
    }
    override fun onDetachedFromWindow() {
        removeCallbacks(reveal)
        spinner.cancel()
        super.onDetachedFromWindow()
    }
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView,visibility)
        // View construction can dispatch this before property initialization.
        if(isAttachedToWindow) updateAnimation()
    }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateAnimation()
    }

    private class InkRing : Drawable() {
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style=Paint.Style.STROKE; strokeCap=Paint.Cap.ROUND
        }
        override fun draw(canvas: Canvas) {
            val side=minOf(bounds.width(),bounds.height()).toFloat()
            val pad=side*.12f
            paint.strokeWidth=side*.065f
            paint.color=Color.rgb(230,219,198)
            canvas.drawArc(pad,pad,side-pad,side-pad,0f,360f,false,paint)
            paint.color=Color.rgb(165,120,59)
            canvas.drawArc(pad,pad,side-pad,side-pad,-90f,255f,false,paint)
        }
        override fun setAlpha(alpha: Int) { paint.alpha=alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter=filter }
        @Deprecated("Drawable opacity") override fun getOpacity()=PixelFormat.TRANSLUCENT
    }

    companion object {
        fun attach(host: ViewGroup)=PoetryLoadingIndicator(host.context).also {
            host.addView(it,ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT))
        }
    }
}
