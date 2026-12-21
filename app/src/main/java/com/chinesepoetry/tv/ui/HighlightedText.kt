package com.chinesepoetry.tv.ui

import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan

fun highlightedText(text: String, keyword: String, vertical: Boolean=false): CharSequence {
    val display=if(vertical) text.toCharArray().joinToString("\n") else text
    if(keyword.isBlank()) return display
    val result=SpannableString(display)
    var start=text.indexOf(keyword,ignoreCase=true)
    while(start>=0) {
        val from=if(vertical) start*2 else start
        val to=if(vertical) (start+keyword.length)*2-1 else start+keyword.length
        result.setSpan(StyleSpan(Typeface.BOLD),from,to,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        result.setSpan(ForegroundColorSpan(Color.rgb(76,43,18)),from,to,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        start=text.indexOf(keyword,start+keyword.length,ignoreCase=true)
    }
    return result
}
