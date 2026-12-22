package com.chinesepoetry.tv.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PoemDisplayTest {
    @Test fun keepsBothClausesAndTheSentenceMark() {
        assertEquals("天门中断楚江开，碧水东流至此回。",
            firstVerse("天门中断楚江开，碧水东流至此回。两岸青山相对出，孤帆一片日边来。"))
    }

    @Test fun lineBreakBetweenClausesDoesNotEndTheSentence() {
        assertEquals("众鸟高飞尽， 孤云独去闲。",
            firstVerse("  众鸟高飞尽，\r\n孤云独去闲。\n相看两不厌，只有敬亭山。  "))
    }

    @Test fun questionAndExclamationAreSentenceEndings() {
        assertEquals("问君能有几多愁？",firstVerse("问君能有几多愁？恰似一江春水向东流。"))
        assertEquals("林花谢了春红，太匆匆！",firstVerse("林花谢了春红，太匆匆！无奈朝来寒雨晚来风。"))
    }

    @Test fun semicolonDoesNotDropTheRestOfTheSentence() {
        assertEquals("日星隐曜，山岳潜形；商旅不行，樯倾楫摧。",
            firstVerse("日星隐曜，山岳潜形；商旅不行，樯倾楫摧。薄暮冥冥，虎啸猿啼。"))
    }

    @Test fun keepsClosingQuotationAfterTheSentence() {
        assertEquals("“逝者如斯夫，不舍昼夜。”",firstVerse("“逝者如斯夫，不舍昼夜。”下一句。"))
    }

    @Test fun unfinishedPreviewAndEmptyTextStayUsable() {
        assertEquals("床前明月光，疑是地上霜",firstVerse(" 床前明月光，疑是地上霜 "))
        assertEquals("",firstVerse(" \r\n "))
    }
}
