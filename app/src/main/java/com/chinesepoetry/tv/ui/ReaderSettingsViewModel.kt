package com.chinesepoetry.tv.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ReaderSettingsState(val size: Int = 24, val status: String = "正在读取设置…", val failed: Boolean = false)

class ReaderSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(ReaderSettingsState())
    val state = mutable.asStateFlow()

    init {
        viewModelScope.launch {
            mutex.withLock {
                val size = withContext(Dispatchers.IO) { preferences().getInt("size", 24) }
                mutable.value = ReaderSettingsState(size, "当前字号：$size")
            }
        }
    }

    fun select(size: Int) {
        if (size !in listOf(24, 28, 32)) return
        viewModelScope.launch {
            mutex.withLock {
                val success = withContext(Dispatchers.IO) { preferences().edit().putInt("size", size).commit() }
                mutable.value = if (success) ReaderSettingsState(size, "已设置为 $size 号字")
                    else mutable.value.copy(status = "保存失败，请重新选择", failed = true)
            }
        }
    }

    private fun preferences() = getApplication<Application>().getSharedPreferences("reader", 0)
}
