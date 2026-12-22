package com.chinesepoetry.tv.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.chinesepoetry.tv.PoetryApplication
import com.chinesepoetry.tv.data.CategorySummary
import com.chinesepoetry.tv.data.Work
import com.chinesepoetry.tv.data.selectDailyPoem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Calendar

data class HomeState(
    val daily: Work? = null, val tomorrow: Work? = null, val excerpt: String = "", val tomorrowExcerpt: String = "",
    val learning: List<CategorySummary> = emptyList(), val flying: List<CategorySummary> = emptyList(),
    val themes: List<CategorySummary> = emptyList(), val authors: List<CategorySummary> = emptyList(),
    val loading: Boolean = true, val failed: Boolean = false,
)

class HomeViewModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {
    val tab = saved.getStateFlow("home_tab", "discover")
    fun selectTab(value: String) {
        if (value in listOf("discover", "mine", "search", "settings")) saved["home_tab"] = value
    }
    private val repository = (application as PoetryApplication).repository
    private val mutableState = MutableStateFlow(HomeState())
    val state = mutableState.asStateFlow()
    private var loadedDate = ""
    private var loading = false

    fun refresh() {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
        if (loading || (loadedDate == date && !state.value.failed)) return
        loading = true
        viewModelScope.launch {
            try {
                val candidates=repository.dailyCandidates()
                val formatter=SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
                val calendar=Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR,1) }
                val tomorrowDate=formatter.format(calendar.time)
                val (daily,tomorrow)=withContext(Dispatchers.Default) {
                    selectDailyPoem(candidates,formatter.parse(date)!!.time) to selectDailyPoem(candidates,formatter.parse(tomorrowDate)!!.time)
                }
                mutableState.value = HomeState(daily=daily?.work,tomorrow=tomorrow?.work,excerpt=daily?.excerpt.orEmpty(),tomorrowExcerpt=tomorrow?.excerpt.orEmpty(),
                    learning=repository.categories("stage").filter { it.id != "stage:all" },
                    flying=repository.categories("flying"), themes=repository.categories("theme"), authors=repository.categories("poet"), loading = false)
                loadedDate = date
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { mutableState.value = HomeState(loading = false, failed = true) }
            finally { loading = false }
        }
    }
}
