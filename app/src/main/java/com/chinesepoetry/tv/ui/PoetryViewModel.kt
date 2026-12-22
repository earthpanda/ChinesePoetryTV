package com.chinesepoetry.tv.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.chinesepoetry.tv.PoetryApplication
import com.chinesepoetry.tv.R
import com.chinesepoetry.tv.data.CategorySummary
import com.chinesepoetry.tv.data.PoetryRepository
import com.chinesepoetry.tv.data.Work
import com.chinesepoetry.tv.data.WorkSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

data class BrowserState(
    val kind: String = "stage",
    val categoryId: String? = null,
    val categoryName: String = "",
    val workId: String? = null,
    val categories: List<CategorySummary> = emptyList(),
    val works: List<WorkSummary> = emptyList(),
    val work: Work? = null,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val failed: Boolean = false,
    val pageError: Boolean = false,
) {
    val key: String get() = workId?.let { "work:$it" } ?: categoryId?.let { "category:$it" } ?: "kind:$kind"
}

data class FavoriteState(val selected: Boolean=false,val ready: Boolean=false)

class PoetryViewModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {
    private val repository = (application as PoetryApplication).repository
    private val mutableState = MutableStateFlow(route())
    val state = mutableState.asStateFlow()
    private val library=(application as PoetryApplication).userLibrary
    private var savingFavorite=false
    private val messageChannel=Channel<Int>(Channel.BUFFERED)
    val messages=messageChannel.receiveAsFlow()
    val favoriteState=combine(state,library.favoriteIds) { browser,ids ->
        FavoriteState(browser.work?.id in ids.orEmpty(),browser.work!=null && ids!=null)
    }.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5000),FavoriteState())
    private var request: Job? = null
    private val lists = object : LinkedHashMap<String, BrowserState>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BrowserState>?) = size > 4
    }

    init {
        reload()
        viewModelScope.launch {
            try { library.loadFavorites() }
            catch(cancelled: CancellationException) { throw cancelled }
            catch(_: Exception) { messageChannel.send(R.string.favorite_load_error) }
        }
    }

    fun toggleFavorite() {
        val id=mutableState.value.work?.id ?: return
        if(savingFavorite) return
        savingFavorite=true
        viewModelScope.launch {
            try {
                library.toggleFavorite(id)
                messageChannel.send(if(id in library.favoriteIds.value.orEmpty()) R.string.favorite_added else R.string.favorite_removed)
            }
            catch(cancelled: CancellationException) { throw cancelled }
            catch(_: Exception) { messageChannel.send(R.string.favorite_save_error) }
            finally { savingFavorite=false }
        }
    }

    private var recordedWork: String? = null
    fun recordRead(id: String) {
        if (recordedWork == id) return
        recordedWork = id
        viewModelScope.launch {
            try { library.recordRead(id) }
            catch(cancelled: CancellationException) { throw cancelled }
            catch(_: Exception) { messageChannel.send(R.string.history_save_error) }
        }
    }

    private fun route() = BrowserState(
        kind = saved["kind"] ?: "stage",
        categoryId = saved["category"], categoryName = saved["category_name"] ?: "",
        workId = saved["work"],
    )

    fun selectKind(kind: String) {
        if (kind !in listOf("stage", "poet", "theme", "flying", "chain")) return
        saved["kind"] = kind
        saved["category"] = null
        saved["category_name"] = ""
        saved["work"] = null
        reload()
    }

    fun openCategory(id: String, name: String) {
        saved["category"] = id
        saved["category_name"] = name
        saved["work"] = null
        reload()
    }

    fun openWork(id: String) {
        saved["work"] = id
        reload()
    }

    fun goBack(): Boolean = when {
        saved.get<String>("work") != null -> { saved["work"] = null; reload(); true }
        saved.get<String>("category") != null -> { saved["category"] = null; reload(); true }
        else -> false
    }

    fun reload() {
        val previous = mutableState.value
        if (previous.workId == null && !previous.loading && !previous.failed) {
            lists[previous.key] = previous.copy(loadingMore=false)
        }
        request?.cancel()
        val destination = route()
        val cached=lists[destination.key]
        if(destination.workId==null && cached!=null) {
            mutableState.value=destination.copy(categories=cached.categories,works=cached.works,
                loading=false,hasMore=cached.hasMore,pageError=cached.pageError)
            return
        }
        mutableState.value = destination
        request = viewModelScope.launch {
            try {
                mutableState.value = when {
                    destination.workId != null -> destination.copy(
                        work = requireNotNull(repository.work(destination.workId)) { "Unknown work" }, loading = false)
                    destination.categoryId != null -> {
                        val page=repository.worksPage(destination.categoryId,0)
                        destination.copy(works=page.items,loading=false,hasMore=page.hasMore)
                    }
                    else -> {
                        val page=repository.categoriesPage(destination.kind,0)
                        destination.copy(categories=page.items,loading=false,hasMore=page.hasMore)
                    }
                }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (error: Exception) {
                Log.e("PoetryContent", "Unable to read content", error)
                mutableState.value = destination.copy(loading = false, failed = true)
            }
        }
    }

    fun loadMore(retry: Boolean=false) {
        val current = mutableState.value
        if (current.loading || current.loadingMore || !current.hasMore || current.workId != null || (current.pageError && !retry)) return
        mutableState.value = current.copy(loadingMore = true,pageError=false)
        request = viewModelScope.launch {
            try {
                val next=if(current.categoryId!=null) {
                    val page=repository.worksPage(current.categoryId,current.works.size)
                    current.copy(works=(current.works+page.items).distinctBy { it.id },hasMore=page.hasMore,loadingMore=false,pageError=false)
                } else {
                    val page=repository.categoriesPage(current.kind,current.categories.size)
                    current.copy(categories=(current.categories+page.items).distinctBy { it.id },hasMore=page.hasMore,loadingMore=false,pageError=false)
                }
                if(mutableState.value.key==current.key) mutableState.value=next
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (error: Exception) {
                Log.e("PoetryContent", "Unable to read next page", error)
                if(mutableState.value.key==current.key) mutableState.value = current.copy(loadingMore = false,pageError=true)
            }
        }
    }
}
