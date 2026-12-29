package com.chinesepoetry.tv.data

import org.junit.Assert.*
import org.junit.Test

class PoetrySelectionTest {
    private fun work(id: String,body: String)=Work(id,"诗题$id","作者",body,"candidate","")
    @Test fun dailySelectionIsStableAndKeepsBothClauses() {
        val works=listOf(work("a","床前明月光，疑是地上霜。举头望明月，低头思故乡。"),
            work("b","众鸟高飞尽，孤云独去闲。相看两不厌，只有敬亭山。"))
        val first=selectDailyPoem(works,86400_000L)
        assertEquals(first,selectDailyPoem(works,86400_000L))
        assertNotEquals(first?.work?.id,selectDailyPoem(works,2*86400_000L)?.work?.id)
        assertEquals(firstSentence(first!!.work.body),first.excerpt)
    }
    @Test fun dailySelectionOnlyUsesCompleteFiveCharacterQuatrains() {
        val bad=listOf(work("a","孤云独去闲。"),work("b","天门中断楚江开，碧水东流至此回。两岸青山相对出，孤帆一片日边来。"))
        assertNull(selectDailyPoem(bad,0))
        val valid=work("c","迟日江山丽，春风花草香。泥融飞燕子，沙暖睡鸳鸯。")
        assertEquals("c",selectDailyPoem(bad+valid,0)?.work?.id)
    }
    @Test fun dailySelectionCountsHanCodePointsAndRejectsMixedLines() {
        fun candidate(first: String) = work("a","$first，春风花草香。泥融飞燕子，沙暖睡鸳鸯。")
        assertNotNull(selectDailyPoem(listOf(candidate("𠀀日江山丽")),0))
        for (first in listOf("𠀀江山丽","迟日江山1","迟日江山🌸","迟日江山あ"))
            assertNull(selectDailyPoem(listOf(candidate(first)),0))
    }
    @Test fun dailySelectionSkipsRepeatedSeparatorsAndRequiresExactlyFourLines() {
        val body = " 迟日江山丽，\r\n春风花草香。\n\n泥融飞燕子\t沙暖睡鸳鸯"
        assertEquals("迟日江山丽，春风花草香。",selectDailyPoem(listOf(work("a",body)),0)?.excerpt)
        assertNull(selectDailyPoem(listOf(work("b",body+"。迟日江山丽。")),0))
    }
    @Test fun recommendationSelectionAvoidsDuplicatesAndOtherGroups() {
        val works=(1..9).map { WorkSummary("$it","诗题$it","作者","首句，后句。") }
        val picked=selectPoems(works+works,3,91,setOf("1","2","3"))
        assertEquals(3,picked.size)
        assertEquals(3,picked.distinctBy { it.id }.size)
        assertTrue(picked.none { it.id in setOf("1","2","3") })
        assertEquals(picked,selectPoems(works.reversed(),3,91,setOf("1","2","3")))
    }

    @Test fun categoryRotationIsStableAndDoesNotRepeatOnConsecutiveDays() {
        for(size in listOf(17,26,60)) {
            val ids=(0 until size).map { "category:$it" }
            val picks=(0L..(size*3).toLong()).map { day ->
                val today=dailyRotation(ids,day,0x712) { it }
                assertEquals(today,dailyRotation(ids.reversed()+ids,day,0x712) { it })
                today.first()
            }
            assertTrue(picks.zipWithNext().all { (today,tomorrow) -> today!=tomorrow })
            assertEquals(size,picks.take(size).distinct().size)
        }
    }

    @Test fun recommendationDaysAdvanceAcrossYearAndLeapDay() {
        assertEquals(1L,recommendationDay("2027-01-01")-recommendationDay("2026-12-31"))
        assertEquals(1L,recommendationDay("2028-02-29")-recommendationDay("2028-02-28"))
        assertEquals(1L,recommendationDay("2028-03-01")-recommendationDay("2028-02-29"))
    }

    @Test fun rotationHandlesEmptySingletonAndNegativeDay() {
        assertTrue(dailyRotation(emptyList<String>(),0,1) { it }.isEmpty())
        assertEquals(listOf("only"),dailyRotation(listOf("only"),-1,1) { it })
        val ids=listOf("a","b","c")
        assertEquals(dailyRotation(ids,2,1) { it },dailyRotation(ids,-1,1) { it })
    }
}
