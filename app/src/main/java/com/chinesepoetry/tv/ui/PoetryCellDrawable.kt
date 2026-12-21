package com.chinesepoetry.tv.ui

import android.graphics.*
import android.graphics.drawable.Drawable

class PoetryCellDrawable(private val density: Float,private val gridded: Boolean): Drawable() {
    var active=false
        set(value) { field=value;invalidateSelf() }
    var feedback=0
        set(value) { field=value;invalidateSelf() }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val dashes=DashPathEffect(floatArrayOf(3*density,4*density),0f)
    override fun isStateful()=true
    override fun onStateChange(state: IntArray): Boolean { invalidateSelf();return true }
    override fun draw(canvas: Canvas) {
        val w=bounds.width().toFloat();val h=bounds.height().toFloat();val inset=2*density
        val focused=state.contains(android.R.attr.state_focused)
        paint.pathEffect=null;paint.style=Paint.Style.FILL
        paint.color=when { feedback>0 -> Color.rgb(228,238,226);feedback<0 -> Color.rgb(246,228,220);active || focused -> Color.rgb(255,252,245);gridded -> Color.rgb(249,244,232);else -> Color.rgb(239,233,218) }
        canvas.drawRoundRect(inset,inset,w-inset,h-inset,6*density,6*density,paint)
        if(gridded) {
            paint.color=0x36C7B797;paint.style=Paint.Style.STROKE;paint.strokeWidth=density;paint.pathEffect=dashes
            val pad=8*density
            canvas.drawLine(pad,pad,w-pad,h-pad,paint);canvas.drawLine(w-pad,pad,pad,h-pad,paint)
            canvas.drawLine(w/2,pad,w/2,h-pad,paint);canvas.drawLine(pad,h/2,w-pad,h/2,paint)
        }
        paint.pathEffect=null;paint.style=Paint.Style.STROKE
        paint.strokeWidth=if(focused) 3*density else if(active || feedback!=0) 2*density else density
        paint.color=when { feedback>0 -> Color.rgb(106,138,114);feedback<0 -> Color.rgb(185,108,92);focused || active -> Color.rgb(184,144,78);else -> Color.rgb(218,204,179) }
        canvas.drawRoundRect(inset,inset,w-inset,h-inset,6*density,6*density,paint)
    }
    override fun setAlpha(alpha: Int) { paint.alpha=alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter=filter }
    @Deprecated("Drawable opacity") override fun getOpacity()=PixelFormat.TRANSLUCENT
}
