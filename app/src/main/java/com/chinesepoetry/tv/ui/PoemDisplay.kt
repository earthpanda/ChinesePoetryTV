package com.chinesepoetry.tv.ui

private val verseEnd=Regex("[，。！？；,.!?;\\r\\n]")
internal fun firstVerse(text: String)=text.trimStart().split(verseEnd,limit=2).first().trim()
