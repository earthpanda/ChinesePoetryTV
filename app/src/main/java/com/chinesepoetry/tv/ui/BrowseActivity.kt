package com.chinesepoetry.tv.ui

import android.os.Bundle
import android.content.Intent
import android.os.Parcelable
import android.view.View
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import androidx.core.view.ViewCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.chinesepoetry.tv.R
import com.chinesepoetry.tv.databinding.ActivityBrowseBinding
import kotlinx.coroutines.launch

class BrowseActivity : AppCompatActivity() {
    private lateinit var binding: ActivityBrowseBinding
    private lateinit var loading: PoetryLoadingIndicator
    private val model: PoetryViewModel by viewModels()
    private val positions = Bundle()
    private val focusIds = Bundle()
    private val readerPositions = Bundle()
    private var renderedKey = ""
    private var restoreFocus = true
    private val cards = CardAdapter(::openCard) { focusIds.putString(renderedKey, it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getBundle("positions")?.let { positions.putAll(it) }
        savedInstanceState?.getBundle("focus_ids")?.let { focusIds.putAll(it) }
        savedInstanceState?.getBundle("reader_positions")?.let { readerPositions.putAll(it) }
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        binding = ActivityBrowseBinding.inflate(layoutInflater)
        setContentView(binding.root)
        loading=PoetryLoadingIndicator.attach(binding.root)
        binding.grid.layoutManager = GridLayoutManager(this, 3)
        binding.grid.adapter = cards
        binding.grid.itemAnimator = null
        binding.favorite.setOnClickListener { model.toggleFavorite() }
        binding.favorite.isFocusable=false
        binding.reader.setOnClickListener { model.toggleFavorite() }
        binding.readerPage.setOnClickListener { model.toggleFavorite() }
        binding.retry.setOnClickListener { restoreFocus = true; model.reload() }
        binding.grid.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val layout = recyclerView.layoutManager as GridLayoutManager
                if (layout.findLastVisibleItemPosition() >= cards.itemCount - 9) model.loadMore()
            }
        })
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                back()
            }
        })
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { model.state.collect(::render) }
                launch {
                    model.favoriteState.collect { state ->
                        binding.favorite.isSelected=state.selected
                        binding.favorite.alpha=if(state.ready) 1f else .55f
                        binding.favorite.isClickable=state.ready
                        binding.reader.isClickable=state.ready
                        binding.readerPage.isClickable=state.ready
                        binding.favorite.setImageResource(if(state.selected) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline)
                        binding.favorite.contentDescription=getString(if(state.selected) R.string.remove_favorite else R.string.add_favorite)
                        ViewCompat.setStateDescription(binding.favorite,getString(if(state.selected) R.string.is_favorite else R.string.not_favorite))
                        ViewCompat.setStateDescription(binding.reader,getString(if(state.selected) R.string.is_favorite else R.string.not_favorite))
                    }
                }
                launch { model.messages.collect { Toast.makeText(this@BrowseActivity,it,Toast.LENGTH_SHORT).show() } }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if(binding.reader.isVisible && event.keyCode in listOf(KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT)) return true
        val confirm = event.keyCode in listOf(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER)
        if (confirm && binding.reader.isVisible && binding.reader.hasFocus()) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) model.toggleFavorite()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun back() {
        val state = model.state.value
        val directWork = intent.getStringExtra("work")
        val directCategory = intent.getStringExtra("category")
        if ((directWork != null && state.workId == directWork) ||
            (directCategory != null && state.categoryId == directCategory && state.workId == null) ||
            !model.goBack()) finish()
    }

    private fun rememberPosition() {
        if (renderedKey.isEmpty()) return
        if (binding.grid.isVisible) positions.putParcelable(renderedKey, binding.grid.layoutManager?.onSaveInstanceState())
        if (binding.reader.isVisible) readerPositions.putInt(renderedKey, binding.reader.scrollY)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        rememberPosition()
        outState.putBundle("positions", positions)
        outState.putBundle("focus_ids", focusIds)
        outState.putBundle("reader_positions", readerPositions)
        super.onSaveInstanceState(outState)
    }

    private fun openCard(row: CardRow) {
        val current = model.state.value
        if(current.kind=="flying") {
            startActivity(Intent(this,FlyingActivity::class.java).putExtra("categoryId",row.id))
            return
        }
        if (current.kind == "chain") {
            startActivity(Intent(this, GameActivity::class.java).putExtra("categoryId", row.id).putExtra("categoryName", row.title))
            return
        }
        if (current.categoryId == null) model.openCategory(row.id, row.title) else model.openWork(row.id)
    }

    private fun render(state: BrowserState) {
        if (renderedKey != state.key) {
            rememberPosition()
            renderedKey = state.key
            restoreFocus = true
            cards.submitList(emptyList())
        }
        binding.heading.isVisible = state.workId == null
        binding.root.setBackgroundColor(ContextCompat.getColor(this,if(state.workId!=null) R.color.reader_paper else R.color.home_paper))
        binding.readerFooter.isVisible=state.workId!=null
        binding.favorite.isVisible=state.work!=null && !state.failed
        binding.heading.text = state.work?.title ?: state.categoryName.ifEmpty {
            getString(when (state.kind) {
                "poet" -> R.string.poets; "theme" -> R.string.themes
                "flying" -> R.string.flying; "chain" -> R.string.chain; else -> R.string.learning
            })
        }
        val empty = !state.loading && !state.failed && state.work == null && state.categories.isEmpty() && state.works.isEmpty()
        loading.setLoading(state.loading)
        binding.messagePanel.isVisible = state.failed || empty
        binding.retry.isVisible = state.failed
        binding.message.setText(if(state.failed) R.string.load_error else R.string.empty)
        binding.grid.isVisible = !state.loading && !binding.messagePanel.isVisible && state.work == null
        binding.reader.isVisible = !state.loading && !binding.messagePanel.isVisible && state.work != null
        if (state.failed && restoreFocus) { binding.retry.requestFocus(); restoreFocus = false }
        if (state.loading || state.failed) return
        state.work?.let { work ->
            binding.poemTitle.text = work.title
            binding.poemAuthor.text = work.author.ifBlank { getString(R.string.unknown_author) }
            binding.body.text = work.body.replace("。", "。\n").replace("！", "！\n").replace("？", "？\n").replace(Regex("\\n{2,}"), "\n").trim()
            lifecycleScope.launch {
                val size = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { getSharedPreferences("reader", MODE_PRIVATE).getInt("size", 24) }
                if (model.state.value.workId == work.id) binding.body.textSize = size.toFloat()
            }
            model.recordRead(work.id)
            if (restoreFocus) {
                val key = state.key
                binding.reader.post {
                    if (renderedKey == key) {
                        binding.reader.scrollTo(0, readerPositions.getInt(key))
                        binding.reader.requestFocus()
                    }
                }
                restoreFocus = false
            }
            return
        }
        val rows = if (state.categoryId == null) state.categories.map {
            CardRow(it.id, it.name, if(it.kind=="flying") "${it.count} 关" else getString(if (it.kind == "chain") R.string.count_questions else R.string.count_works, it.count))
        } else state.works.map {
            CardRow(it.id, it.title, firstVerse(it.preview))
        }
        val key = state.key
        cards.submitList(rows) {
            if (renderedKey != key || !restoreFocus || rows.isEmpty()) return@submitList
            @Suppress("DEPRECATION")
            val saved = positions.getParcelable<Parcelable>(key)
            val target = rows.indexOfFirst { it.id == focusIds.getString(key) }.coerceAtLeast(0)
            if (saved != null) binding.grid.layoutManager?.onRestoreInstanceState(saved)
            binding.grid.doOnNextLayout {
                if (renderedKey == key) binding.grid.findViewHolderForAdapterPosition(target)?.itemView?.requestFocus()
            }
            if (saved == null) binding.grid.scrollToPosition(target)
            binding.grid.requestLayout()
            restoreFocus = false
        }
    }

}
