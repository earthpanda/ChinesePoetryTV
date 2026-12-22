package com.chinesepoetry.tv.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.KeyEvent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.chinesepoetry.tv.databinding.ActivityHomeBinding
import com.chinesepoetry.tv.content.HomeCardAction
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityHomeBinding
    private val model: HomeViewModel by viewModels()
    private lateinit var panels: HomePanels
    private lateinit var rows: HomeRowsAdapter
    private var openingCard=false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HomeCardAction.parse(intent.getStringExtra(HomeCardAction.EXTRA_ACTION))?.let { action ->
            openingCard=true
            val destination=when(action) {
                is HomeCardAction.Work -> Intent(this,BrowseActivity::class.java).putExtra("work",action.id)
                is HomeCardAction.Flying -> Intent(this,FlyingActivity::class.java).putExtra("categoryId","flying:${action.keyword}")
                HomeCardAction.Chain -> Intent(this,GameActivity::class.java).putExtra("categoryId","chain:mixed").putExtra("categoryName","诗词接龙")
            }
            startActivity(destination)
            finish()
            return
        }
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        binding=ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        rows=HomeRowsAdapter(::openTile,::openWork,model::refresh,savedInstanceState?.getBundle("home_rows"),learningHeight())
        binding.homeScroll.adapter=rows
        panels=HomePanels(this,binding,model,::openWork) {
            rows.focusCalendar(binding.homeScroll) { binding.recommend.hasFocus() && binding.homeScroll.isVisible }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { model.state.collect(rows::update) }
                launch { model.tab.collect { if(it=="discover") rows.requestPrewarm() } }
            }
        }
        if (savedInstanceState==null) binding.recommend.post { panels.restoreTabFocus() }
    }

    override fun onStart() { super.onStart(); if(!openingCard) { model.refresh(); panels.refresh() } }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if(::rows.isInitialized && event.action==KeyEvent.ACTION_DOWN && event.keyCode in
            KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER) rows.noteNavigation()
        if(::panels.isInitialized && panels.handleMenu(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if(::rows.isInitialized) outState.putBundle("home_rows",rows.saveRows())
        super.onSaveInstanceState(outState)
    }

    private fun openTile(tile: HomeTile) {
        when(tile.kind) {
            "flying" -> startActivity(Intent(this,FlyingActivity::class.java).putExtra("categoryId",tile.id))
            "chain" -> startActivity(Intent(this,GameActivity::class.java).putExtra("categoryId","chain:mixed").putExtra("categoryName","诗词接龙"))
            else -> startActivity(Intent(this,BrowseActivity::class.java).putExtra("kind",tile.kind)
                .putExtra("category",tile.id).putExtra("category_name",tile.title))
        }
    }

    private fun openWork(id: String) { startActivity(Intent(this,BrowseActivity::class.java).putExtra("work",id)) }
}
