package com.chinesepoetry.tv.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.chinesepoetry.tv.PoetryApplication
import com.chinesepoetry.tv.data.FlyingLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class FlyingPhase { PLAYING, WRONG, REVEALED, COMPLETE }
data class FlyingState(val level: FlyingLevel?=null,val position: Int=0,val total: Int=0,
    val assignments: List<Int> = emptyList(),val active: Int=0,val phase: FlyingPhase=FlyingPhase.PLAYING,
    val deadline: Long=0,val solved: Int=0,val revealed: Int=0,val loading: Boolean=true,val failed: Boolean=false)

class FlyingViewModel(application: Application,private val saved: SavedStateHandle): AndroidViewModel(application) {
    private val content=(application as PoetryApplication).flyingContent
    val categoryId: String=saved["categoryId"] ?: ""
    val keyword: String=categoryId.substringAfter(':')
    private var levels: List<FlyingLevel> = emptyList()
    private val mutable=MutableStateFlow(FlyingState())
    val state=mutable.asStateFlow()
    private var timer: Job?=null
    private var request: Job?=null
    init { load() }

    fun load() {
        request?.cancel()
        mutable.value=mutable.value.copy(loading=true,failed=false)
        request=viewModelScope.launch {
            try { levels=content.levels(categoryId);showCurrent(restore=true) }
            catch(cancelled: CancellationException) { throw cancelled }
            catch(_: Exception) { mutable.value=mutable.value.copy(loading=false,failed=true) }
        }
    }

    private fun randomized(base: FlyingLevel): FlyingLevel {
        val oldId=saved.get<String>("levelId")
        val oldHoles=saved.get<IntArray>("holes")?.toList().orEmpty()
        val oldBank=saved.get<ArrayList<String>>("bank").orEmpty()
        val countFirst=base.holes.count { it<base.first.length }
        val valid=oldId==base.id && oldHoles.size==base.holes.size && oldHoles.distinct().size==oldHoles.size &&
            oldHoles.all { it in base.verse.indices } && oldHoles.count { it<base.first.length }==countFirst &&
            oldHoles.map { base.verse[it].toString() }.sorted()==oldBank.sorted()
        if(valid) return base.copy(holes=oldHoles,bank=oldBank)
        val holes=(base.first.indices.shuffled(Random.Default).take(countFirst)+
            base.second.indices.shuffled(Random.Default).take(base.holes.size-countFirst).map { it+base.first.length }).sorted()
        val bank=holes.map { base.verse[it].toString() }.shuffled(Random.Default)
        saved["levelId"]=base.id;saved["holes"]=holes.toIntArray();saved["bank"]=ArrayList(bank)
        saved["assignments"]=IntArray(holes.size) { -1 }
        return base.copy(holes=holes,bank=bank)
    }

    private fun showCurrent(restore: Boolean=false) {
        timer?.cancel();timer=null
        if(saved.get<Boolean>("completed")==true) {
            mutable.value=FlyingState(position=levels.size,total=levels.size,phase=FlyingPhase.COMPLETE,
                solved=saved["solved"] ?: 0,revealed=saved["revealed"] ?: 0,loading=false)
            return
        }
        val index=(saved.get<Int>("index") ?: 0).coerceIn(levels.indices)
        saved["index"]=index
        val level=randomized(levels[index])
        val stored=if(restore) saved.get<IntArray>("assignments")?.toList() else null
        val values=stored?.takeIf { it.size==level.holes.size && it.all { v -> v==-1 || v in level.bank.indices } && it.filter { v -> v>=0 }.distinct().size==it.count { v -> v>=0 } }
            ?: List(level.holes.size) { -1 }
        val phase=if(restore) runCatching { FlyingPhase.valueOf(saved["phase"] ?: "PLAYING") }.getOrDefault(FlyingPhase.PLAYING) else FlyingPhase.PLAYING
        mutable.value=FlyingState(level,index+1,levels.size,values,(saved.get<Int>("active") ?: 0).coerceIn(level.holes.indices),phase,
            if(restore) saved["deadline"] ?: 0L else 0L,saved["solved"] ?: 0,saved["revealed"] ?: 0,loading=false)
        persist()
        if(phase==FlyingPhase.WRONG || phase==FlyingPhase.REVEALED) schedule()
    }

    private fun persist() {
        val current=mutable.value
        saved["assignments"]=current.assignments.toIntArray();saved["active"]=current.active
        saved["phase"]=current.phase.name;saved["deadline"]=current.deadline
        saved["solved"]=current.solved;saved["revealed"]=current.revealed
    }

    fun selectSlot(index: Int) {
        val s=mutable.value
        if(s.phase!=FlyingPhase.PLAYING || index !in s.assignments.indices) return
        mutable.value=s.copy(active=index);persist()
    }

    fun clearSlot(index: Int) {
        val s=mutable.value
        if(s.phase!=FlyingPhase.PLAYING || index !in s.assignments.indices) return
        val values=s.assignments.toMutableList();values[index]=-1
        mutable.value=s.copy(assignments=values,active=index);persist()
    }

    fun chooseToken(index: Int) {
        val s=mutable.value;val level=s.level ?: return
        if(s.loading || s.phase!=FlyingPhase.PLAYING || index !in level.bank.indices) return
        val values=s.assignments.toMutableList();val owner=values.indexOf(index)
        if(owner>=0) {
            values[owner]=-1;mutable.value=s.copy(assignments=values,active=owner);persist();return
        }
        values[s.active]=index
        val next=values.indices.firstOrNull { it>s.active && values[it]<0 } ?: values.indices.firstOrNull { values[it]<0 } ?: s.active
        mutable.value=s.copy(assignments=values,active=next);persist();checkComplete()
    }

    fun hint() {
        val s=mutable.value;val level=s.level ?: return
        if(s.phase!=FlyingPhase.PLAYING || s.loading) return
        fun right(i: Int)=s.assignments[i]>=0 && level.bank[s.assignments[i]]==level.verse[level.holes[i]].toString()
        val slot=if(!right(s.active)) s.active else s.assignments.indices.firstOrNull { !right(it) } ?: return
        val expected=level.verse[level.holes[slot]].toString()
        val token=level.bank.indices.firstOrNull { level.bank[it]==expected && it !in s.assignments }
            ?: level.bank.indices.first { candidate -> level.bank[candidate]==expected && s.assignments.indexOf(candidate).let { it<0 || !right(it) } }
        val values=s.assignments.toMutableList();val old=values.indexOf(token)
        if(old>=0) values[old]=-1
        values[slot]=token
        val next=values.indices.firstOrNull { values[it]<0 } ?: slot
        mutable.value=s.copy(assignments=values,active=next);persist();checkComplete()
    }

    fun reveal() {
        val s=mutable.value;val level=s.level ?: return
        if(s.phase!=FlyingPhase.PLAYING || s.loading) return
        val available=level.bank.indices.toMutableList()
        val values=level.holes.map { hole ->
            val token=available.first { level.bank[it]==level.verse[hole].toString() };available.remove(token);token
        }
        mutable.value=s.copy(assignments=values,phase=FlyingPhase.REVEALED,deadline=System.currentTimeMillis()+3000L,revealed=s.revealed+1)
        persist();schedule()
    }

    private fun checkComplete() {
        val s=mutable.value;val level=s.level ?: return
        if(s.assignments.any { it<0 }) return
        val correct=s.assignments.indices.all { level.bank[s.assignments[it]]==level.verse[level.holes[it]].toString() }
        (getApplication<Application>() as PoetryApplication).audio.feedback(correct)
        if(correct) { mutable.value=s.copy(solved=s.solved+1);persist();advance() }
        else {
            mutable.value=s.copy(phase=FlyingPhase.WRONG,deadline=System.currentTimeMillis()+1800L)
            persist();schedule()
        }
    }

    private fun schedule() {
        timer?.cancel()
        val s=mutable.value
        val remaining=(s.deadline-System.currentTimeMillis()).coerceIn(0L,if(s.phase==FlyingPhase.REVEALED) 3000L else 1800L)
        timer=viewModelScope.launch { delay(remaining);timer=null;advance() }
    }

    private fun advance() {
        if(mutable.value.position>=levels.size) {
            saved["completed"]=true
            mutable.value=mutable.value.copy(phase=FlyingPhase.COMPLETE,deadline=0L)
            persist();return
        }
        saved["index"]=(saved.get<Int>("index") ?: 0)+1
        saved["levelId"]="";saved["active"]=0;showCurrent()
    }

    fun restart() {
        timer?.cancel();saved["index"]=0;saved["completed"]=false;saved["levelId"]=""
        saved["solved"]=0;saved["revealed"]=0;saved["active"]=0
        showCurrent()
    }
}
