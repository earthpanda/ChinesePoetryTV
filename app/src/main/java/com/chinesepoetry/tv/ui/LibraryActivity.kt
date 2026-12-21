package com.chinesepoetry.tv.ui

import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.chinesepoetry.tv.PoetryApplication
import com.chinesepoetry.tv.R
import com.chinesepoetry.tv.data.CategorySummary
import com.chinesepoetry.tv.data.SearchCursor
import com.chinesepoetry.tv.databinding.ActivityLibraryBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class LibraryState(val rows: List<CardRow> = emptyList(),val status: String="",val loading: Boolean=false,
    val authors: List<CategorySummary> = emptyList(),val keyword: String="",val hasMore: Boolean=false,
    val loadingMore: Boolean=false,val pageError: Boolean=false)
class LibraryViewModel(application: Application,private val saved: SavedStateHandle): AndroidViewModel(application) {
    private val repo=(application as PoetryApplication).repository
    private val library=(application as PoetryApplication).userLibrary
    val searchMode=saved.get<String>("mode")=="search"
    val pane=saved.getStateFlow("library_view",if(saved.get<String>("mode")=="favorites") "favorites" else "recent")
    val query: String get()=saved["query"] ?: ""
    private val mutable=MutableStateFlow(LibraryState(status=if(searchMode) "输入关键词，搜索本地诗词" else ""))
    private var request: Job?=null
    private var searchCursor=SearchCursor()
    private val personal=if(searchMode) null else LibraryPager(viewModelScope,pane,library.favoriteIds,library.recentHistory) { ids ->
        repo.summaries(ids).map { CardRow(it.id,it.title,firstVerse(it.preview)) }
    }
    val state: StateFlow<LibraryState> = personal?.state ?: mutable.asStateFlow()
    fun isPaneCurrent()=personal?.isCurrent()==true
    fun loadMoreLibrary(retry: Boolean=false) {
        if(retry) refresh()
        personal?.loadMore(retry)
    }
    init {
        if(!searchMode) {
            refresh()
        } else if(query.isNotBlank()) search(query)
    }

    fun selectPane(value: String) {
        if(value !in listOf("recent","favorites") || searchMode || pane.value==value) return
        saved["library_view"]=value
        personal?.displayCached()
    }

    fun refresh() {
        if(searchMode) return
        viewModelScope.launch {
            try {
                library.loadFavorites()
                library.recentIds()
                personal?.retryFailed()
            } catch(cancelled: CancellationException) { throw cancelled }
            catch(_: Exception) { personal?.readFailed() }
        }
    }

    fun search(text: String) {
        saved["query"]=text
        request?.cancel()
        searchCursor=SearchCursor()
        val keyword=text.trim()
        if(keyword.isBlank()) { mutable.value=LibraryState(status="搜索作者、诗词标题或正文"); return }
        request=viewModelScope.launch {
            delay(250)
            mutable.value=LibraryState(status="正在寻诗…",loading=true,keyword=keyword)
            try {
                coroutineScope {
                    val authors=async { repo.searchAuthors(keyword) }
                    val page=repo.searchPage(keyword,SearchCursor())
                    val names=authors.await()
                    searchCursor=page.cursor
                    val rows=page.hits.map { CardRow(it.work.id,it.work.title,if(it.bodyMatch) it.work.preview.replace('\n',' ').trim() else firstVerse(it.work.preview)) }
                    mutable.value=LibraryState(rows,searchStatus(names.size,rows.size,page.hasMore),authors=names,keyword=keyword,hasMore=page.hasMore)
                }
            } catch(cancelled: CancellationException) { throw cancelled }
            catch(_: Exception) { mutable.value=LibraryState(status="搜索失败，请重新搜索",keyword=keyword) }
        }
    }

    fun loadMoreSearch(retry: Boolean=false) {
        val before=mutable.value
        if(!searchMode || before.loading || before.loadingMore || !before.hasMore || before.keyword!=query.trim() || (before.pageError && !retry)) return
        val cursor=searchCursor
        mutable.value=before.copy(loadingMore=true,pageError=false)
        request=viewModelScope.launch {
            try {
                val page=repo.searchPage(before.keyword,cursor)
                val rows=(before.rows+page.hits.map { CardRow(it.work.id,it.work.title,if(it.bodyMatch) it.work.preview.replace('\n',' ').trim() else firstVerse(it.work.preview)) }).distinctBy { it.id }
                val more=page.hasMore && page.cursor!=cursor && rows.size>before.rows.size
                searchCursor=page.cursor
                mutable.value=before.copy(rows=rows,status=searchStatus(before.authors.size,rows.size,more),hasMore=more,loadingMore=false,pageError=false)
            } catch(cancelled: CancellationException) { throw cancelled }
            catch(_: Exception) { mutable.value=before.copy(loadingMore=false,pageError=true) }
        }
    }

    private fun searchStatus(authors: Int, works: Int, more: Boolean) =
        if(authors==0 && works==0 && !more) "没有找到相关内容" else "$authors 位作者 · $works 首诗词${if(more) " · 下滑继续加载" else ""}"
}

class LibraryActivity: AppCompatActivity() {
    private val model: LibraryViewModel by viewModels()
    private lateinit var binding: ActivityLibraryBinding
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        binding=ActivityLibraryBinding.inflate(layoutInflater); setContentView(binding.root)
        val loading=PoetryLoadingIndicator.attach(binding.root)
        binding.title.text=if(model.searchMode) "搜索" else "我的"
        binding.searchBar.isVisible=model.searchMode
        binding.libraryTabs.isVisible=!model.searchMode
        binding.favoritesTab.setOnClickListener { model.selectPane("favorites") }
        binding.recentTab.setOnClickListener { model.selectPane("recent") }
        val adapter=PoetryResultsAdapter(
            openWork={ startActivity(Intent(this,BrowseActivity::class.java).putExtra("work",it)) },
            openAuthor={ tile -> startActivity(Intent(this,BrowseActivity::class.java).putExtra("kind","poet")
                .putExtra("category",tile.id).putExtra("category_name",tile.title)) },
            retry={ if(model.searchMode) model.loadMoreSearch(true) else model.loadMoreLibrary(true) },
            loadMore={ if(model.searchMode) model.loadMoreSearch() else model.loadMoreLibrary() },
            showHeadings=model.searchMode)
        binding.results.adapter=adapter; binding.results.itemAnimator=null
        binding.query.setText(model.query)
        binding.query.doAfterTextChanged { model.search(it?.toString().orEmpty()) }
        binding.submit.setOnClickListener { model.search(binding.query.text.toString()); binding.results.requestFocus() }
        binding.query.setOnEditorActionListener { _, action, _ ->
            if(action==EditorInfo.IME_ACTION_SEARCH) { model.search(binding.query.text.toString()); true } else false
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    model.state.collect { state ->
                        loading.setLoading(model.searchMode && state.loading)
                        binding.status.text=if(state.loading) "" else state.status
                        adapter.show(state) {}
                    }
                }
                launch {
                    model.pane.collect { pane ->
                        binding.favoritesTab.isSelected=pane=="favorites"
                        binding.recentTab.isSelected=pane=="recent"
                    }
                }
            }
        }
        if(savedInstanceState==null) {
            if(model.searchMode) binding.query.requestFocus()
            else if(model.pane.value=="favorites") binding.favoritesTab.requestFocus() else binding.recentTab.requestFocus()
        }
    }
    override fun onStart() { super.onStart(); model.refresh() }
}
