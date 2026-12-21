package com.chinesepoetry.tv.ui

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import kotlin.math.ceil

/** A short-lived paper-and-gold countdown; only this small view redraws. */
class PoetryCountdownView @JvmOverloads constructor(context: Context,attrs: AttributeSet?=null): View(context,attrs) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val arc=RectF()
    private val ink=Rect()
    private var deadline=0L
    fun setDeadline(value: Long) { if(deadline!=value) { deadline=value;invalidate() } }
    override fun onDraw(canvas: Canvas) {
        val remaining=(deadline-System.currentTimeMillis()).coerceIn(0L,3000L)
        if(deadline==0L) return
        val cx=width/2f;val cy=height/2f;val d=resources.displayMetrics.density
        val radius=minOf(width,height)/2f-5*d
        paint.style=Paint.Style.FILL;paint.color=Color.rgb(247,239,222)
        canvas.drawCircle(cx,cy,radius,paint)
        paint.style=Paint.Style.STROKE;paint.strokeWidth=2*d;paint.color=Color.rgb(229,213,182)
        canvas.drawCircle(cx,cy,radius,paint)
        paint.strokeWidth=3*d;paint.strokeCap=Paint.Cap.ROUND;paint.color=Color.rgb(180,144,84)
        arc.set(cx-radius,cy-radius,cx+radius,cy+radius)
        canvas.drawArc(arc,-90f,360f*remaining/3000f,false,paint)
        val digit=ceil(remaining/1000.0).toInt().coerceIn(1,3).toString()
        paint.style=Paint.Style.FILL;paint.color=Color.rgb(151,111,54);paint.typeface=Typeface.SERIF
        paint.textSize=TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,28f,resources.displayMetrics)
        paint.getTextBounds(digit,0,digit.length,ink)
        canvas.drawText(digit,cx-ink.width()/2f-ink.left,cy-ink.height()/2f-ink.top,paint)
        if(remaining>0 && isShown) postInvalidateOnAnimation()
    }
}
