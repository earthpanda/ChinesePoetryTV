package com.chinesepoetry.tv.ui

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.chinesepoetry.tv.R
import com.chinesepoetry.tv.databinding.ActivityGameBinding
import kotlinx.coroutines.launch

class GameActivity : AppCompatActivity() {
    private lateinit var binding: ActivityGameBinding
    private lateinit var loading: PoetryLoadingIndicator
    private val model: GameViewModel by viewModels()
    private var displayedId: String?=null
    private var wasCompleted=false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        binding=ActivityGameBinding.inflate(layoutInflater)
        setContentView(binding.root)
        loading=PoetryLoadingIndicator.attach(binding.root)
        binding.title.text=if(model.isChain) getString(R.string.chain) else model.categoryName
        val choices=listOf(binding.choice0,binding.choice1,binding.choice2,binding.choice3)
        choices.forEachIndexed { i,button -> button.setOnClickListener { model.answer(i) } }
        binding.retry.setOnClickListener { model.load(restore=true) }
        binding.restart.setOnClickListener { displayedId=null;model.restart() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.state.collect { state ->
                    binding.score.text=getString(R.string.score,state.answered,state.correct)
                    loading.setLoading(state.loading)
                    binding.status.isVisible=state.failed
                    binding.status.setText(R.string.load_error)
                    binding.retry.isVisible=state.failed
                    binding.content.isVisible=!state.completed && !state.failed && state.question!=null
                    binding.summaryPanel.isVisible=state.completed
                    if(state.completed) {
                        binding.summaryResult.text=getString(R.string.round_result,state.correct,model.roundSize,state.correct*100/model.roundSize)
                        if(!wasCompleted) binding.restart.post { binding.restart.requestFocus() }
                        wasCompleted=true
                        return@collect
                    }
                    wasCompleted=false
                    if(state.failed) binding.retry.requestFocus()
                    val question=state.question ?: return@collect
                    val position=if(state.selection==null) state.answered+1 else state.answered
                    binding.progress.text=if(model.isChain) getString(R.string.round_progress,position,model.roundSize) else getString(R.string.practice_number,position)
                    val known=question.prompt.substringAfter('\n').trim()
                    binding.prompt.text=if(model.isChain) {
                        if(question.prompt.startsWith("接上一句")) "（　　），$known。" else "$known，（　　）。"
                    } else question.prompt
                    choices.forEachIndexed { i,button ->
                        button.text=state.choices[i]
                        button.isClickable=state.selection==null && !state.loading
                        val right=state.selection!=null && state.choices[i]==question.answer
                        val wrong=state.selection==i && !right
                        button.setBackgroundResource(when { right -> R.drawable.answer_correct; wrong -> R.drawable.answer_wrong; else -> R.drawable.focus_surface })
                        button.setTextColor(Color.parseColor(when { right -> "#3F6851"; wrong -> "#A04E42"; else -> "#625947" }))
                    }
                    val wrong=state.selection?.let { state.choices[it]!=question.answer } ?: false
                    binding.result.isVisible=wrong && !state.loading
                    if(displayedId!=question.id) {
                        displayedId=question.id
                        binding.content.scrollTo(0,0)
                        choices.first().post {
                            if(model.state.value.question?.id==question.id && !model.state.value.completed) choices.first().requestFocus()
                        }
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if(event.repeatCount>0 && event.keyCode in listOf(KeyEvent.KEYCODE_DPAD_CENTER,KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER)) return true
        return super.dispatchKeyEvent(event)
    }
}
