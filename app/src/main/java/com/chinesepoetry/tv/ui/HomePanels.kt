package com.chinesepoetry.tv.ui

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AlertDialog
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import android.os.Parcelable
import com.chinesepoetry.tv.R
import com.chinesepoetry.tv.PoetryApplication
import com.chinesepoetry.tv.BuildConfig
import com.chinesepoetry.tv.update.AppUpdater
import com.chinesepoetry.tv.update.PoetryUpdates
import com.chinesepoetry.tv.databinding.ActivityHomeBinding
import com.chinesepoetry.tv.databinding.ViewHomeMineBinding
import com.chinesepoetry.tv.databinding.ViewHomeSearchBinding
import com.chinesepoetry.tv.databinding.ViewHomeSettingsBinding
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine

/** Keeps the primary destinations and their view state within the home screen. */
class HomePanels(
    private val activity: AppCompatActivity,
    private val home: ActivityHomeBinding,
    private val model: HomeViewModel,
    private val openWork: (String) -> Unit,
    private val enterDiscover: () -> Unit,
) {
    private val tabs: Map<String, View> = linkedMapOf(
        "discover" to home.recommend, "mine" to home.mine,
        "search" to home.search, "settings" to home.settings,
    )
    private var active = ""
    private var mine: ViewHomeMineBinding? = null
    private var search: ViewHomeSearchBinding? = null
    private var settings: ViewHomeSettingsBinding? = null
    private val mineModel by lazy { libraryModel("home_mine", "recent") }
    private val searchModel by lazy { libraryModel("home_search", "search") }
    private val settingsModel by lazy { ViewModelProvider(activity)[ReaderSettingsViewModel::class.java] }
    private val itemMenu by lazy { LibraryItemMenu(activity) }
    private data class MineFocus(val id: String,val index: Int,val pane: String)
    private var pendingMineFocus: MineFocus?=null
    private var renderMine: (() -> Unit)?=null
    private val mineScroll=mutableMapOf<String,Parcelable?>()

    init {
        home.recommend.text = "发现"
        val navigation = tabs.values.toList()
        tabs.forEach { (name, button) ->
            val index = navigation.indexOf(button)
            button.nextFocusLeftId = navigation[(index-1).coerceAtLeast(0)].id
            button.nextFocusRightId = navigation[(index+1).coerceAtMost(navigation.lastIndex)].id
            button.setOnKeyListener { _, key, event ->
                if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        val next = (index + if (key == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1).coerceIn(navigation.indices)
                        navigation[next].requestFocus()
                    }
                    true
                } else if (key == KeyEvent.KEYCODE_DPAD_DOWN && name == "discover") {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) enterDiscover()
                    true
                } else false
            }
            button.isFocusableInTouchMode = true
            button.setOnClickListener { select(name); if (name == "discover") model.refresh() }
            button.setOnFocusChangeListener { _, focused -> if (focused) select(name) }
        }
        home.recommend.nextFocusDownId = R.id.daily
        show(model.tab.value)
        val discoverLoading=PoetryLoadingIndicator.attach(home.root)
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { model.tab.collect(::show) }
                launch {
                    combine(model.state,model.tab) { state,tab -> state.loading && tab=="discover" }
                        .collect(discoverLoading::setLoading)
                }
            }
        }
        activity.onBackPressedDispatcher.addCallback(activity) {
            hideKeyboard()
            val tab = tabs.getValue(active)
            when {
                !tab.hasFocus() -> tab.requestFocus()
                active != "discover" -> { select("discover"); home.recommend.requestFocus() }
                else -> activity.finish()
            }
        }
    }

    fun restoreTabFocus() { tabs.getValue(model.tab.value).requestFocus() }

    fun refresh() { if (active == "mine") mineModel.refresh() }

    fun handleMenu(event: KeyEvent): Boolean {
        val panel=mine ?: return false
        if(active!="mine" || event.keyCode!=KeyEvent.KEYCODE_MENU) return false
        val pane=mineModel.pane.value
        return itemMenu.handle(event,target={
            if(active!="mine" || mineModel.pane.value!=pane) null else {
                (panel.mineResults.adapter as? PoetryResultsAdapter)?.workTarget()
            }
        },history=pane=="recent") { target ->
            if(active=="mine" && mineModel.pane.value==pane) {
                pendingMineFocus=MineFocus(target.row.id,target.position,pane)
                renderMine?.invoke()
                mineModel.refresh()
            }
        }
    }

    private fun select(name: String) {
        model.selectTab(name)
        show(name)
    }

    private fun show(name: String) {
        if (active == name) return
        if (active == "search") hideKeyboard()
        when (name) {
            "mine" -> ensureMine()
            "search" -> ensureSearch()
            "settings" -> ensureSettings()
        }
        home.homeScroll.isVisible = name == "discover"
        mine?.root?.isVisible = name == "mine"
        search?.root?.isVisible = name == "search"
        settings?.root?.isVisible = name == "settings"
        tabs.forEach { (key, button) -> button.isSelected = key == name }
        active = name
        if (name == "mine") mineModel.refresh()
    }

    private fun attach(view: View) {
        view.id = View.generateViewId()
        home.root.addView(view, ConstraintLayout.LayoutParams(0, 0).apply {
            startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            topToBottom = home.homeHeader.id
            bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
        })
    }

    private fun libraryModel(key: String, mode: String): LibraryViewModel {
        val factory = viewModelFactory {
            initializer {
                val saved = createSavedStateHandle().apply { this["mode"] = mode }
                LibraryViewModel(activity.application, saved)
            }
        }
        return ViewModelProvider(activity, factory)[key, LibraryViewModel::class.java]
    }

    private fun ensureMine() {
        if (mine != null) return
        val panel = ViewHomeMineBinding.inflate(activity.layoutInflater)
        mine = panel; attach(panel.root)
        val adapter = PoetryResultsAdapter(openWork,{ _ -> },
            retry={ mineModel.loadMoreLibrary(retry=true) },loadMore={ mineModel.loadMoreLibrary() },showHeadings=false)
        panel.mineResults.adapter = adapter; panel.mineResults.itemAnimator = null
        lockHorizontalFocus(listOf(panel.mineFavorites,panel.mineRecent))
        var restorePane: String?=null
        fun pane(value: String) {
            if (mineModel.pane.value == value) return
            mineScroll[mineModel.pane.value]=panel.mineResults.layoutManager?.onSaveInstanceState()
            restorePane=value
            pendingMineFocus=null
            mineModel.selectPane(value)
        }
        panel.mineFavorites.setOnClickListener { pane("favorites") }
        panel.mineRecent.setOnClickListener { pane("recent") }
        panel.mineFavorites.setOnFocusChangeListener { _, focused -> if (focused) pane("favorites") }
        panel.mineRecent.setOnFocusChangeListener { _, focused -> if (focused) pane("recent") }
        panel.mineFavorites.nextFocusUpId = home.mine.id
        panel.mineRecent.nextFocusUpId = home.mine.id
        fun render(state: LibraryState) {
            if(panel.mineStatus.text.toString()!=state.status) panel.mineStatus.text = state.status
            panel.mineStatus.isVisible=state.status.isNotBlank() && (state.rows.isEmpty() || !state.loading)
            val committed = {
                if(restorePane==mineModel.pane.value && state==mineModel.state.value && mineModel.isPaneCurrent()) {
                    val previous=mineScroll[mineModel.pane.value]
                    if(previous!=null) panel.mineResults.layoutManager?.onRestoreInstanceState(previous)
                    else panel.mineResults.scrollToPosition(0)
                    restorePane=null
                }
                val restore=pendingMineFocus
                if(restore!=null && !state.loading && state==mineModel.state.value &&
                    restore.pane==mineModel.pane.value && mineModel.isPaneCurrent()) {
                    pendingMineFocus=null
                    if(active=="mine") {
                        if(state.rows.isEmpty()) {
                            (if(restore.pane=="favorites") panel.mineFavorites else panel.mineRecent).requestFocus()
                        } else {
                            adapter.focusWork(restore.id,restore.index) {
                                active=="mine" && mineModel.pane.value==restore.pane
                            }
                        }
                    }
                }
                Unit
            }
            adapter.show(state,committed)
        }
        renderMine={ render(mineModel.state.value) }
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { mineModel.state.collect(::render) }
                launch {
                    mineModel.pane.collect { pane ->
                        panel.mineFavorites.isSelected = pane == "favorites"
                        panel.mineRecent.isSelected = pane == "recent"
                        home.mine.nextFocusDownId = if (pane == "favorites") panel.mineFavorites.id else panel.mineRecent.id
                    }
                }
            }
        }
        home.mine.nextFocusDownId = if (mineModel.pane.value == "favorites") panel.mineFavorites.id else panel.mineRecent.id
    }

    private fun ensureSearch() {
        if (search != null) return
        val panel = ViewHomeSearchBinding.inflate(activity.layoutInflater)
        search = panel; attach(panel.root)
        val loading=PoetryLoadingIndicator.attach(panel.root)
        val adapter = PoetryResultsAdapter(openWork, { tile ->
            activity.startActivity(Intent(activity,BrowseActivity::class.java).putExtra("kind","poet")
                .putExtra("category",tile.id).putExtra("category_name",tile.title))
        }, retry={ searchModel.loadMoreSearch(retry=true) },loadMore={ searchModel.loadMoreSearch() })
        panel.searchResults.adapter = adapter; panel.searchResults.itemAnimator = null
        panel.searchQuery.setText(searchModel.query)
        panel.searchQuery.doAfterTextChanged { searchModel.search(it?.toString().orEmpty()) }
        fun submit() { hideKeyboard(); searchModel.search(panel.searchQuery.text.toString()) }
        panel.searchSubmit.setOnClickListener { submit() }
        panel.searchQuery.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) { submit(); true } else false
        }
        panel.searchQuery.nextFocusUpId = home.search.id
        panel.searchSubmit.nextFocusUpId = home.search.id
        home.search.nextFocusDownId = panel.searchQuery.id
        var displayedQuery: String?=null
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                searchModel.state.collect { state ->
                    loading.setLoading(state.loading)
                    val status=if(state.loading) "" else state.status
                    if(panel.searchStatus.text.toString()!=status) panel.searchStatus.text=status
                    val changed=displayedQuery!=state.keyword
                    displayedQuery=state.keyword
                    adapter.show(state) {
                        if(changed) panel.searchResults.scrollToPosition(0)
                    }
                }
            }
        }
    }

    private fun ensureSettings() {
        if (settings != null) return
        val panel = ViewHomeSettingsBinding.inflate(activity.layoutInflater)
        settings = panel; attach(panel.root)
        val sizes = linkedMapOf(36 to panel.readerSizeComfort, 42 to panel.readerSizeLarge, 48 to panel.readerSizeLargest)
        lockHorizontalFocus(sizes.values.toList())
        lockHorizontalFocus(listOf(panel.backgroundMusic,panel.answerEffects))
        lockHorizontalFocus(listOf(panel.musicCredits))
        lockHorizontalFocus(listOf(panel.checkUpdates))
        panel.readerSizeComfort.nextFocusDownId=panel.backgroundMusic.id
        panel.readerSizeLarge.nextFocusDownId=panel.answerEffects.id
        panel.readerSizeLargest.nextFocusDownId=panel.answerEffects.id
        panel.backgroundMusic.nextFocusUpId=panel.readerSizeComfort.id
        panel.answerEffects.nextFocusUpId=panel.readerSizeLarge.id
        panel.backgroundMusic.nextFocusDownId=panel.musicCredits.id
        panel.answerEffects.nextFocusDownId=panel.musicCredits.id
        panel.musicCredits.nextFocusUpId=panel.backgroundMusic.id
        panel.musicCredits.nextFocusDownId=panel.checkUpdates.id
        panel.checkUpdates.nextFocusUpId=panel.musicCredits.id
        panel.checkUpdates.nextFocusDownId=panel.checkUpdates.id
        panel.appVersion.text = "当前版本 ${BuildConfig.VERSION_NAME}"
        panel.checkUpdates.setOnClickListener {
            AppUpdater.checkAndPrompt(activity,activity.lifecycleScope,PoetryUpdates.REPOSITORY)
        }
        sizes.forEach { (size, button) ->
            button.nextFocusUpId = home.settings.id
            button.setOnClickListener { settingsModel.select(size) }
        }
        home.settings.nextFocusDownId = panel.readerSizeComfort.id
        val audio = (activity.application as PoetryApplication).audio
        panel.backgroundMusic.setOnClickListener { audio.setMusic(!audio.settings.value.music) }
        panel.answerEffects.setOnClickListener { audio.setEffects(!audio.settings.value.effects) }
        panel.musicCredits.setOnClickListener {
            val dialog=AlertDialog.Builder(activity).setTitle(R.string.music_credits_title)
                .setMessage(R.string.music_credits_text).setPositiveButton("关闭", null).show()
            dialog.findViewById<TextView>(android.R.id.message)?.textSizePt=24f
            dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.textSizePt=30f
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply {
                textSizePt=27f
                minWidth=activity.pt(132)
                minHeight=activity.pt(72)
                setPadding(activity.pt(24),activity.pt(12),activity.pt(24),activity.pt(12))
            }
            dialog.window?.setLayout(minOf(activity.pt(960),(home.root.width*.9f).toInt()),ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    settingsModel.state.collect { state ->
                        sizes.forEach { (size, button) -> button.isSelected = size == state.size }
                        panel.settingsStatus.text = state.status
                        panel.settingsStatus.isVisible = state.failed
                        home.settings.nextFocusDownId = sizes.getValue(state.size.takeIf { it in sizes } ?: 36).id
                    }
                }
                launch {
                    audio.settings.collect { state ->
                        panel.backgroundMusic.text = "背景音乐：${if (state.music) "开" else "关"}"
                        panel.answerEffects.text = "答题音效：${if (state.effects) "开" else "关"}"
                        panel.backgroundMusic.isEnabled = state.ready
                        panel.answerEffects.isEnabled = state.ready
                        panel.audioStatus.text = state.error
                        panel.audioStatus.isVisible = state.error.isNotBlank()
                    }
                }
            }
        }
    }

    private fun lockHorizontalFocus(views: List<View>) {
        views.forEachIndexed { index, view ->
            view.nextFocusLeftId=views[(index-1).coerceAtLeast(0)].id
            view.nextFocusRightId=views[(index+1).coerceAtMost(views.lastIndex)].id
            view.setOnKeyListener { _, key, event ->
                if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        views[(index + if(key == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1).coerceIn(views.indices)].requestFocus()
                    }
                    true
                } else false
            }
        }
    }

    private fun hideKeyboard() {
        (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(home.root.windowToken, 0)
    }
}
