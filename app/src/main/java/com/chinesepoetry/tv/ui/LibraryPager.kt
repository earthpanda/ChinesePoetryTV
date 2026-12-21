package com.chinesepoetry.tv.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** Maintains independent, ordered page windows for personal collections. */
class LibraryPager(
    private val scope: CoroutineScope,
    private val active: StateFlow<String>,
    favorites: StateFlow<List<String>?>,
    recent: StateFlow<List<String>?>,
    private val read: suspend (List<String>) -> List<CardRow>,
) {
    private val sources=mapOf("favorites" to favorites,"recent" to recent)
    private val cache=mutableMapOf<String,LibraryState>()
    private val snapshots=mutableMapOf<String,List<String>>()
    private val offsets=mutableMapOf<String,Int>()
    private val generations=mutableMapOf<String,Long>()
    private val jobs=mutableMapOf<String,Job>()
    private val mutable=MutableStateFlow(LibraryState())
    val state=mutable.asStateFlow()

    init {
        sources.forEach { (name,source) ->
            scope.launch { source.filterNotNull().collect { reload(name,it) } }
        }
        scope.launch { active.collect { displayCached() } }
    }

    fun displayCached() { mutable.value=cache[active.value] ?: LibraryState() }

    fun isCurrent(): Boolean = snapshots.containsKey(active.value) &&
        snapshots[active.value]==sources[active.value]?.value

    private fun publish(name: String,value: LibraryState) {
        cache[name]=value
        if(active.value==name) mutable.value=value
    }

    private fun status(name: String,rows: List<CardRow>,more: Boolean): String =
        if(rows.isNotEmpty() || more) "" else if(name=="favorites")
            "还没有收藏，在诗词详情页按确定收藏" else "还没有阅读记录，去发现页读一首吧"

    private fun reload(name: String,ids: List<String>) {
        jobs[name]?.cancel()
        val generation=(generations[name] ?: 0L)+1
        generations[name]=generation
        val end=maxOf(PAGE_SIZE,offsets[name] ?: 0).coerceAtMost(ids.size)
        jobs[name]=scope.launch {
            try {
                val rows=if(end==0) emptyList() else read(ids.take(end))
                if(generations[name]!=generation || sources[name]?.value!=ids) return@launch
                snapshots[name]=ids; offsets[name]=end
                val more=end<ids.size
                publish(name,LibraryState(rows,status(name,rows,more),hasMore=more))
            } catch(cancelled: CancellationException) { throw cancelled }
            catch(_: Exception) {
                if(generations[name]==generation && sources[name]?.value==ids)
                    publish(name,(cache[name] ?: LibraryState()).copy(
                        status="记录加载失败，请在下方重试",loadingMore=false,pageError=true))
            }
        }
    }

    fun retryFailed() {
        if(cache[active.value]?.pageError==true) loadMore(retry=true)
    }

    fun readFailed() {
        val name=active.value
        publish(name,(cache[name] ?: LibraryState()).copy(status="记录加载失败，请在下方重试",pageError=true))
    }

    fun loadMore(retry: Boolean=false) {
        val name=active.value
        val ids=sources[name]?.value ?: return
        val before=cache[name] ?: return
        if(jobs[name]?.isActive==true) return
        if(snapshots[name]!=ids) {
            if(retry) reload(name,ids)
            return
        }
        if(retry && before.pageError && !before.hasMore) { reload(name,ids); return }
        if(!before.hasMore || before.loadingMore || (before.pageError && !retry)) return
        val start=offsets[name] ?: 0
        val end=(start+PAGE_SIZE).coerceAtMost(ids.size)
        val generation=generations[name]
        publish(name,before.copy(loadingMore=true,pageError=false))
        jobs[name]=scope.launch {
            try {
                val next=read(ids.subList(start,end))
                if(generations[name]!=generation || sources[name]?.value!=ids) return@launch
                val rows=(before.rows+next).distinctBy { it.id }
                offsets[name]=end
                val more=end<ids.size
                publish(name,before.copy(rows=rows,status=status(name,rows,more),hasMore=more,
                    loadingMore=false,pageError=false))
            } catch(cancelled: CancellationException) { throw cancelled }
            catch(_: Exception) {
                if(generations[name]==generation && sources[name]?.value==ids)
                    publish(name,before.copy(loadingMore=false,pageError=true))
            }
        }
    }

    companion object { const val PAGE_SIZE=20 }
}
