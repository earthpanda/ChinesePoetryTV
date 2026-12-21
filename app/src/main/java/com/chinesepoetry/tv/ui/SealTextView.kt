package com.chinesepoetry.tv.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView

/** Centers the stamp character by its visible glyph rather than line metrics. */
class SealTextView @JvmOverloads constructor(context: Context, attrs: AttributeSet?=null) : AppCompatTextView(context,attrs) {
    private val inkBounds=Rect()
    init { setHorizontallyScrolling(false) }

    override fun onDraw(canvas: Canvas) {
        val value=text.toString()
        if(value.isEmpty()) return
        paint.color=currentTextColor
        paint.textAlign=Paint.Align.LEFT
        paint.getTextBounds(value,0,value.length,inkBounds)
        val x=paddingLeft+(width-paddingLeft-paddingRight-inkBounds.width())/2f-inkBounds.left
        val y=paddingTop+(height-paddingTop-paddingBottom-inkBounds.height())/2f-inkBounds.top
        canvas.drawText(value,x,y,paint)
    }
}
