package com.chinesepoetry.tv.data

import android.content.Context
import com.chinesepoetry.tv.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class HomePoetryCard(val id: String,val title: String,val subtitle: String,val image: Int,val actionId: String,val group: String="")
data class HomePoetryDeck(val day: String,val cards: List<HomePoetryCard>)

class HomeContentRepository(private val context: Context,private val poetry: PoetryRepository) {
    private val mutex=Mutex()
    private var cached: HomePoetryDeck?=null

    suspend fun deck(): HomePoetryDeck=withContext(Dispatchers.IO) {
        mutex.withLock {
            val format=SimpleDateFormat("yyyy-MM-dd",Locale.ROOT)
            val day=format.format(Date())
            cached?.takeIf { it.day==day } ?: try {
                prepare(day,format.parse(day)!!.time).also { cached=it }
            } catch(cancelled: CancellationException) { throw cancelled }
            catch(_: Exception) { fallback(day) }
        }
    }

    private suspend fun prepare(day: String,start: Long): HomePoetryDeck {
        val seed=day.hashCode()
        val dayNumber=recommendationDay(day)
        val daily=requireNotNull(selectDailyPoem(poetry.dailyCandidates(),start))
        val excluded=mutableSetOf(daily.work.id)
        val flying=dailyRotation(poetry.categories("flying").filter { it.count>0 },dayNumber,0x321) { it.id }.first()
        val cards=mutableListOf(
            HomePoetryCard("daily",daily.work.title,daily.excerpt,R.drawable.home_daily_landscape,"work:${daily.work.id}"),
            HomePoetryCard("flying","飞花令 · ${flying.name}","拾字成诗，字里寻趣",R.drawable.home_flying_landscape,flying.id),
            HomePoetryCard("chain","诗词接龙","接一句诗，赴二十题之约",R.drawable.home_chain_landscape,"chain:mixed"))
        val author=dailyRotation(poetry.categories("poet").filter { it.count>=4 }.take(26),dayNumber,0x712) { it.id }.first()
        val authorWorks=selectPoems(poetry.works(author.id,0),3,seed,excluded)
        require(authorWorks.size==3)
        val authorImages=listOf(R.drawable.home_poet_1_landscape,R.drawable.home_poet_2_landscape,R.drawable.home_poet_3_landscape)
        for((index,work) in authorWorks.withIndex()) {
            excluded.add(work.id)
            cards.add(HomePoetryCard("poet${index+1}",work.title,firstSentence(work.preview),authorImages[index],"work:${work.id}","推荐诗人 · ${author.name}"))
        }
        // Four earlier works can overlap a theme; seven guarantees three remaining works.
        val themes=dailyRotation(poetry.categories("theme").filter { it.count>=7 },dayNumber,0x953) { it.id }
        val themeImages=listOf(R.drawable.home_theme_1_landscape,R.drawable.home_theme_2_landscape,R.drawable.home_theme_3_landscape)
        for(theme in themes) {
            val selected=selectPoems(poetry.works(theme.id,0),3,seed xor theme.id.hashCode(),excluded)
            if(selected.size!=3) continue
            for((index,work) in selected.withIndex()) cards.add(HomePoetryCard("theme${index+1}",work.title,firstSentence(work.preview),themeImages[index],"work:${work.id}","推荐主题 · ${theme.name}"))
            break
        }
        require(cards.size==9 && cards.map { it.actionId }.distinct().size==9)
        return HomePoetryDeck(day,cards)
    }

    private fun fallback(day: String): HomePoetryDeck {
        val items=context.resources.openRawResource(R.raw.home_seed).bufferedReader().use { JSONObject(it.readText()).getJSONArray("items") }
        val cards=List(items.length()) { i ->
            val row=items.getJSONObject(i)
            @Suppress("DiscouragedApi")
            val image=context.resources.getIdentifier(row.getString("image"),"drawable",context.packageName)
            HomePoetryCard(row.getString("id"),row.getString("title"),row.getString("subtitle"),image,row.getString("actionId"),row.optString("group"))
        }
        return HomePoetryDeck(day,cards)
    }
}
