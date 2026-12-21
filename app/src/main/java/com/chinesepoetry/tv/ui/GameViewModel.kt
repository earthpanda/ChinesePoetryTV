package com.chinesepoetry.tv.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.chinesepoetry.tv.PoetryApplication
import com.chinesepoetry.tv.data.GameQuestion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import org.json.JSONArray

data class PracticeState(
    val question: GameQuestion? = null,
    val choices: List<String> = emptyList(),
    val selection: Int? = null,
    val answered: Int = 0,
    val correct: Int = 0,
    val loading: Boolean = true,
    val failed: Boolean = false,
    val completed: Boolean = false,
)

class GameViewModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {
    private val repository = (application as PoetryApplication).repository
    val categoryName: String = saved["categoryName"] ?: ""
    private val categoryId: String = saved["categoryId"] ?: ""
    val isChain=categoryId.startsWith("chain:")
    val roundSize=if(isChain) 20 else 0
    private val mutable = MutableStateFlow(PracticeState())
    val state = mutable.asStateFlow()
    private var request: Job? = null
    private var autoAdvance: Job? = null

    init { load(restore = true) }

    fun load(restore: Boolean = false) {
        request?.cancel()
        autoAdvance?.cancel()
        autoAdvance=null
        if(isChain && saved.get<Boolean>("completed")==true) {
            mutable.value=PracticeState(answered=saved["answered"] ?: 0,correct=saved["correct"] ?: 0,loading=false,completed=true)
            return
        }
        mutable.value = mutable.value.copy(loading = true, failed = false)
        request = viewModelScope.launch {
            try {
                val previous = saved.get<String>("questionId") ?: ""
                val seen=saved.get<ArrayList<String>>("seenIds").orEmpty()
                val question = requireNotNull(if (restore && previous.isNotEmpty()) repository.question(previous)
                    else if(isChain) repository.unseenQuestion(categoryId,seen)
                    else repository.nextQuestion(categoryId, previous)) { "No practice question" }
                require(question.categoryId == categoryId)
                val array = JSONArray(question.choicesJson)
                val choices = List(array.length()) { array.getString(it) }
                require(choices.size == 4 && choices.count { it == question.answer } == 1)
                if (!restore || previous.isEmpty()) {
                    saved["selection"] = null
                    saved["advanceAt"] = 0L
                }
                if(isChain && question.id !in seen) saved["seenIds"]=ArrayList(seen+question.id)
                saved["questionId"] = question.id
                mutable.value = PracticeState(question, choices, saved["selection"],
                    saved["answered"] ?: 0, saved["correct"] ?: 0, loading = false)
                mutable.value.selection?.let { selected ->
                    if(choices[selected]==question.answer) {
                        autoAdvance=viewModelScope.launch { advance() }
                    } else scheduleAdvance()
                }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (error: Exception) {
                Log.e("PoetryContent", "Unable to read practice question", error)
                mutable.value = mutable.value.copy(loading = false, failed = true)
            }
        }
    }

    fun answer(index: Int) {
        val current = mutable.value
        if (current.loading || current.failed || current.completed || current.selection != null || index !in current.choices.indices) return
        val correct = current.choices[index] == current.question?.answer
        (getApplication<Application>() as PoetryApplication).audio.feedback(correct)
        saved["selection"] = index
        saved["answered"] = current.answered + 1
        saved["correct"] = current.correct + if (correct) 1 else 0
        mutable.value = current.copy(selection = index, answered = current.answered + 1,
            correct = current.correct + if (correct) 1 else 0)
        if(correct) advance() else {
            saved["advanceAt"]=System.currentTimeMillis()+WRONG_FEEDBACK_MS
            scheduleAdvance()
        }
    }

    private fun scheduleAdvance() {
        autoAdvance?.cancel()
        val remaining=((saved.get<Long>("advanceAt") ?: 0L)-System.currentTimeMillis()).coerceIn(0L,WRONG_FEEDBACK_MS)
        autoAdvance=viewModelScope.launch {
            delay(remaining)
            autoAdvance=null
            advance()
        }
    }

    private fun advance() {
        val current = mutable.value
        if (current.selection == null || current.loading || current.failed || current.completed) return
        saved["advanceAt"]=0L
        if(isChain && current.answered>=roundSize) {
            saved["completed"]=true
            mutable.value=current.copy(completed=true)
            return
        }
        load()
    }

    fun restart() {
        request?.cancel();autoAdvance?.cancel()
        saved["questionId"]=""
        saved["selection"]=null
        saved["answered"]=0
        saved["correct"]=0
        saved["completed"]=false
        saved["seenIds"]=arrayListOf<String>()
        saved["advanceAt"]=0L
        mutable.value=PracticeState()
        load()
    }

    companion object { private const val WRONG_FEEDBACK_MS=1800L }
}
