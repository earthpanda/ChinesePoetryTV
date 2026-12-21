package com.chinesepoetry.tv.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class FlyingLevel(val id: String,val workId: String,val title: String,val author: String,
    val first: String,val second: String,val difficulty: Int,val holes: List<Int>,val bank: List<String>) {
    val verse: String get()=first+second
}

class FlyingRepository(private val context: Context) {
    private val mutex=Mutex()
    private var catalog: List<Pair<CategorySummary,String>>?=null
    private val cache=object: LinkedHashMap<String,List<FlyingLevel>>(3,.75f,true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String,List<FlyingLevel>>?)=size>3
    }
    private fun readCatalog(): List<Pair<CategorySummary,String>> {
        catalog?.let { return it }
        val json=context.assets.open("content/flying/index.json").bufferedReader().use { JSONObject(it.readText()) }
        require(json.getInt("schemaVersion")==1)
        val array=json.getJSONArray("categories")
        return List(array.length()) { i ->
            val row=array.getJSONObject(i)
            CategorySummary(row.getString("id"),row.getString("name"),"flying",row.getInt("count")) to row.getString("file")
        }.also { catalog=it }
    }
    suspend fun categories()=withContext(Dispatchers.IO) { mutex.withLock { readCatalog().map { it.first } } }
    suspend fun levels(categoryId: String): List<FlyingLevel> = withContext(Dispatchers.IO) {
        mutex.withLock {
            cache[categoryId] ?: run {
                val (category,file)=readCatalog().first { it.first.id==categoryId }
                require(file.matches(Regex("u[0-9a-f]+\\.json")))
                val json=context.assets.open("content/flying/$file").bufferedReader().use { JSONObject(it.readText()) }
                require(json.getString("categoryId")==categoryId)
                val array=json.getJSONArray("levels")
                List(array.length()) { i ->
                    val row=array.getJSONObject(i);val holes=row.getJSONArray("holes");val bank=row.getJSONArray("bank")
                    FlyingLevel(row.getString("id"),row.getString("work_id"),row.getString("title"),row.getString("author"),
                        row.getString("first"),row.getString("second"),row.getInt("difficulty"),
                        List(holes.length()) { holes.getInt(it) },List(bank.length()) { bank.getString(it) }).also { level ->
                        require(level.holes.size==level.bank.size && level.holes.distinct().size==level.holes.size)
                        require(level.holes.all { it in level.verse.indices })
                        require(level.bank.all { it.length==1 })
                        require(level.holes.map { level.verse[it].toString() }.sorted()==level.bank.sorted())
                    }
                }.also { require(it.size==category.count && it.isNotEmpty());cache[categoryId]=it }
            }
        }
    }
}
