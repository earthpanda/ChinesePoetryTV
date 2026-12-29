package com.chinesepoetry.tv.data

import kotlin.random.Random
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal fun firstSentence(text: String): String {
    val verse = buildString {
        for (ch in text.trim()) {
            if (!ch.isWhitespace()) append(ch)
            else if (lastOrNull() != ' ') append(' ')
        }
    }
    val end=verse.indexOfFirst { it in "。！？.!?" }
    if(end<0) return verse
    var until=end+1
    while(until<verse.length && verse[until] in "。！？.!?…\"'”’」』）》】") until++
    return verse.substring(0,until)
}

internal data class DailyPoem(val work: Work,val excerpt: String)

private fun quatrainLines(body: String): List<String>? {
    val lines = ArrayList<String>(4)
    var start = 0
    for (end in 0..body.length) {
        if (end < body.length && !body[end].isWhitespace() && body[end] !in "，。！？、；,!?;") continue
        if (end > start) {
            val line = body.substring(start, end)
            if (lines.size == 4 || !line.hasExactlyHanCharacters(5)) return null
            lines.add(line)
        }
        start = end + 1
    }
    return lines.takeIf { it.size == 4 }
}

internal fun selectDailyPoem(works: List<Work>,dayStartMillis: Long): DailyPoem? {
    val candidates=works.mapNotNull { work ->
        quatrainLines(work.body)?.let { lines -> work to lines }
    }
    if(candidates.isEmpty()) return null
    val dayNumber=dayStartMillis/86_400_000L
    val index=((dayNumber*7919L%candidates.size+candidates.size)%candidates.size).toInt()
    val selected=candidates[index]
    return DailyPoem(selected.first,selected.second.take(2).joinToString("，")+"。")
}

internal fun selectPoems(works: List<WorkSummary>,count: Int,seed: Int,excluded: Set<String>): List<WorkSummary> =
    works.distinctBy { it.id }.filterNot { it.id in excluded }.sortedBy { it.id }.shuffled(Random(seed)).take(count)

internal fun recommendationDay(date: String): Long =
    SimpleDateFormat("yyyy-MM-dd",Locale.ROOT).apply {
        isLenient=false
        timeZone=TimeZone.getTimeZone("UTC")
    }.parse(date)!!.time / 86_400_000L

/** A stable shuffled cycle changes every day without adjacent repeats. */
internal fun <T> dailyRotation(items: List<T>,day: Long,salt: Int,id: (T) -> String): List<T> {
    val cycle=items.distinctBy(id).sortedBy(id).shuffled(Random(salt))
    if(cycle.isEmpty()) return emptyList()
    val index=((day % cycle.size + cycle.size) % cycle.size).toInt()
    return cycle.drop(index)+cycle.take(index)
}
