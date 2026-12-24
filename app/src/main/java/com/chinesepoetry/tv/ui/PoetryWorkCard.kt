package com.chinesepoetry.tv.ui

import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import com.chinesepoetry.tv.R

/** Fixed label bounds shared by search results and personal collections. */
class PoetryWorkCard(context: Context): FrameLayout(context) {
    private val title=TextView(context).apply {
        textSizePt = 31.5f; setTextColor(Color.rgb(98,89,71))
        setSingleLine(true); ellipsize=TextUtils.TruncateAt.END
        gravity=Gravity.CENTER_VERTICAL
        isDuplicateParentStateEnabled=true
    }
    private val subtitle=TextView(context).apply {
        textSizePt = 22.5f; setTextColor(Color.rgb(153,137,109))
        setSingleLine(true); ellipsize=TextUtils.TruncateAt.END
        gravity=Gravity.CENTER_VERTICAL
        isDuplicateParentStateEnabled=true
    }
    private var bound: CardRow?=null
    private var query=""
    init {
        setPadding(context.pt(24),context.pt(24),context.pt(24),context.pt(24))
        setBackgroundResource(R.drawable.focus_surface)
        isFocusable=true; isFocusableInTouchMode=true; isClickable=true
        addView(title,LayoutParams(LayoutParams.MATCH_PARENT,context.pt(42),Gravity.TOP).apply { topMargin=context.pt(16.5) })
        addView(subtitle,LayoutParams(LayoutParams.MATCH_PARENT,context.pt(33),Gravity.TOP).apply { topMargin=context.pt(70.5) })
        setOnFocusChangeListener { view,_ -> view.updatePoetryFocus() }
    }
    fun bind(row: CardRow,keyword: String) {
        if(bound==row && query==keyword) return
        if(bound?.title!=row.title || query!=keyword) title.text=highlightedText(row.title,keyword)
        if(bound?.subtitle!=row.subtitle || query!=keyword) subtitle.text=highlightedText(row.subtitle,keyword)
        contentDescription="${row.title}，${row.subtitle}"
        bound=row; query=keyword
    }
    fun resetFocusVisual() {
        animate().cancel(); scaleX=1f; scaleY=1f
    }
}
