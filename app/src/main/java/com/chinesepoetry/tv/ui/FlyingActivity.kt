package com.chinesepoetry.tv.ui

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import androidx.activity.viewModels
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.chinesepoetry.tv.R
import com.chinesepoetry.tv.databinding.ActivityFlyingBinding
import kotlinx.coroutines.launch

class FlyingActivity: DesignPointsActivity() {
    private lateinit var binding: ActivityFlyingBinding
    private lateinit var loading: PoetryLoadingIndicator
    private val model: FlyingViewModel by viewModels()
    private data class HoleView(val view: TextView,val index: Int,val background: PoetryCellDrawable)
    private val holes=mutableListOf<HoleView>()
    private val tokens=mutableListOf<TextView>()
    private var renderedKey=""
    private var previousPhase=FlyingPhase.PLAYING
    private var completed=false
    private val compact: Boolean get()=resources.displayMetrics.heightPixels / (resources.displayMetrics.widthPixels / 1920f) < 1050f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        binding=ActivityFlyingBinding.inflate(layoutInflater);setContentView(binding.root)
        loading=PoetryLoadingIndicator.attach(binding.root)
        binding.title.text="飞花令 · ${model.keyword}"
        binding.retry.setOnClickListener { model.load() }
        binding.hint.setOnClickListener { model.hint() }
        binding.answer.setOnClickListener { model.reveal() }
        binding.restart.setOnClickListener { renderedKey="";model.restart() }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { model.state.collect(::render) } }
    }

    private fun character(text: String,side: Int,interactive: Boolean,gridded: Boolean): TextView = TextView(this).apply {
        setSingleLine(true)
        id=View.generateViewId();this.text=text;gravity=Gravity.CENTER
        textSizePt = if(compact) 33f else 42f;typeface=Typeface.SERIF;includeFontPadding=false
        setTextColor(Color.parseColor("#62553D"));isFocusable=interactive;isClickable=interactive
        background=PoetryCellDrawable(this@FlyingActivity,gridded)
        layoutParams=ConstraintLayout.LayoutParams(pt(side),pt(side))
    }

    private fun pack(row: ConstraintLayout,views: List<TextView>,side: Int) {
        row.removeAllViews()
        views.forEachIndexed { i,view ->
            val params=view.layoutParams as ConstraintLayout.LayoutParams
            params.topToTop=0;params.bottomToBottom=0
            if(i==0) { params.startToStart=0;params.horizontalChainStyle=ConstraintLayout.LayoutParams.CHAIN_PACKED }
            else { params.startToEnd=views[i-1].id;params.marginStart=pt(if(view.text=="，" || view.text=="。") 6 else 15) }
            if(i==views.lastIndex) params.endToEnd=0 else params.endToStart=views[i+1].id
            row.addView(view,params)
        }
        row.layoutParams.height=pt(side+12);row.requestLayout()
    }

    private fun buildLevel(state: FlyingState) {
        val level=state.level ?: return
        holes.clear();tokens.clear()
        val side=if(compact) 72 else 114
        listOf(binding.firstLine,binding.secondLine).forEachIndexed { lineIndex,row ->
            val line=if(lineIndex==0) level.first else level.second
            val offset=if(lineIndex==0) 0 else level.first.length
            val views=line.mapIndexed { index,char ->
                val hole=level.holes.indexOf(offset+index)
                character(if(hole>=0) "" else char.toString(),side,hole>=0,hole>=0).also { cell ->
                    if(hole>=0) {
                        holes.add(HoleView(cell,hole,cell.background as PoetryCellDrawable))
                        cell.setOnFocusChangeListener { _,focused -> if(focused) model.selectSlot(hole) }
                        cell.setOnClickListener {
                            model.clearSlot(hole)
                            tokens.firstOrNull()?.requestFocus()
                        }
                    }
                }
            }.toMutableList()
            views+=character(if(lineIndex==0) "，" else "。",side,false,false).apply {
                background=null
                minWidth=pt(48)
                setPadding(pt(6),0,pt(6),0)
                setSingleLine(true)
                layoutParams=ConstraintLayout.LayoutParams(ConstraintLayout.LayoutParams.WRAP_CONTENT,pt(side))
            }
            pack(row,views,side)
        }
        binding.source.text="《${level.title}》 · ${level.author}"
        binding.bank.removeAllViews()
        var previousRow=0
        val bankSide=if(compact) 72 else 96
        level.bank.indices.chunked(6).forEach { indices ->
            val row=ConstraintLayout(this).apply { id=View.generateViewId() }
            row.layoutParams=ConstraintLayout.LayoutParams(0,pt(bankSide+12)).apply {
                startToStart=0;endToEnd=0
                if(previousRow==0) topToTop=0 else { topToBottom=previousRow;topMargin=pt(12) }
            }
            binding.bank.addView(row)
            val views=indices.map { index ->
                character(level.bank[index],bankSide,true,true).also { cell ->
                    cell.setOnClickListener {
                        val key=renderedKey
                        val withdrawing=index in model.state.value.assignments
                        model.chooseToken(index)
                        cell.post {
                            val current=model.state.value
                            if(renderedKey==key && current.phase==FlyingPhase.PLAYING) {
                                if(withdrawing) { cell.requestFocus();return@post }
                                val next=tokens.indices.firstOrNull { it>index && it !in current.assignments }
                                    ?: tokens.indices.firstOrNull { it !in current.assignments }
                                next?.let { tokens[it].requestFocus() }
                            }
                        }
                    }
                    tokens.add(cell)
                }
            }
            pack(row,views,bankSide);previousRow=row.id
        }
        if(state.phase==FlyingPhase.PLAYING) tokens.firstOrNull()?.post {
            if(model.state.value.level?.id==level.id && model.state.value.phase==FlyingPhase.PLAYING) tokens.firstOrNull()?.requestFocus()
        }
    }

    private fun render(state: FlyingState) {
        loading.setLoading(state.loading)
        binding.status.isVisible=state.failed
        binding.status.setText(R.string.load_error)
        binding.retry.isVisible=state.failed
        binding.content.isVisible=!state.loading && !state.failed && state.phase!=FlyingPhase.COMPLETE
        binding.summary.isVisible=state.phase==FlyingPhase.COMPLETE
        binding.countdown.visibility=if(state.phase==FlyingPhase.REVEALED) View.VISIBLE else View.INVISIBLE
        binding.countdown.setDeadline(if(state.phase==FlyingPhase.REVEALED) state.deadline else 0L)
        binding.progress.text=if(state.total>0) "第 ${state.position} / ${state.total} 关" else ""
        if(state.failed) binding.retry.requestFocus()
        if(state.phase==FlyingPhase.COMPLETE) {
            binding.instruction.text=""
            binding.summaryText.text="本组练习已完成\n填对 ${state.solved} / ${state.total} 关\n查看答案 ${state.revealed} 关"
            if(!completed) binding.restart.post { binding.restart.requestFocus() }
            completed=true;return
        }
        completed=false
        val level=state.level ?: return
        val key=level.id+level.holes.joinToString()+level.bank.joinToString()
        if(renderedKey!=key) { renderedKey=key;buildLevel(state);binding.content.scrollTo(0,0) }
        val playing=state.phase==FlyingPhase.PLAYING
        val tier=listOf("入门","进阶","挑战")[level.difficulty]
        binding.instruction.text=when(state.phase) {
            FlyingPhase.REVEALED -> "答案已补齐 · 倒计时结束后进入下一关"
            FlyingPhase.WRONG -> "错字标红，正确字标绿 · 即将进入下一关"
            else -> "$tier · ${level.holes.size} 个空 · 选字填诗"
        }
        holes.forEach { hole ->
            val token=state.assignments[hole.index]
            val text=if(token>=0) level.bank[token] else ""
            hole.view.text=text;hole.view.isClickable=playing
            hole.view.isSelected=playing && state.active==hole.index
            hole.view.contentDescription="第 ${if(level.holes[hole.index]<level.first.length) 1 else 2} 句，第 ${level.holes[hole.index] % level.first.length+1} 字，${text.ifEmpty { "空格" }}"
            val feedback=if(!playing && token>=0) if(text==level.verse[level.holes[hole.index]].toString()) 1 else -1 else 0
            hole.background.active=playing && state.active==hole.index
            hole.background.feedback=feedback
            hole.view.setTextColor(Color.parseColor(when { feedback>0 -> "#3F6851";feedback<0 -> "#A04E42";else -> "#62553D" }))
        }
        val activeView=holes.firstOrNull { it.index==state.active }?.view
        tokens.forEachIndexed { index,cell ->
            val used=index in state.assignments
            cell.alpha=if(used) .35f else 1f;cell.isClickable=playing
            cell.contentDescription="选字：${level.bank[index]}${if(used) "，已填入，再按撤回" else ""}"
            activeView?.let { cell.nextFocusUpId=it.id }
        }
        binding.hint.isClickable=playing;binding.answer.isClickable=playing
        binding.hint.alpha=if(playing) 1f else .45f;binding.answer.alpha=if(playing) 1f else .45f
        if(state.phase==FlyingPhase.REVEALED && previousPhase!=FlyingPhase.REVEALED) binding.content.smoothScrollTo(0,0)
        previousPhase=state.phase
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if(event.repeatCount>0 && event.keyCode in listOf(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER)) return true
        return super.dispatchKeyEvent(event)
    }
}
