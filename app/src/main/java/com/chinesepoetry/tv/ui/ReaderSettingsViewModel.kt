package com.chinesepoetry.tv.ui

import android.app.Application
import android.content.SharedPreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal object ReaderTextSizes {
    val supported = listOf(36, 42, 48)
    fun read(preferences: SharedPreferences): Int {
        // Older versions stored 24/28/32; preserve their appearance on the design canvas.
        val legacy = preferences.getInt("size", 24)
        val fallback = when (legacy) { 28 -> 42; 32 -> 48; else -> 36 }
        return preferences.getInt("size_pt", fallback).takeIf { it in supported } ?: 36
    }
}

data class ReaderSettingsState(val size: Int = 36, val status: String = "正在读取设置…", val failed: Boolean = false)

class ReaderSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(ReaderSettingsState())
    val state = mutable.asStateFlow()

    init {
        viewModelScope.launch {
            mutex.withLock {
                val size = withContext(Dispatchers.IO) { ReaderTextSizes.read(preferences()) }
                mutable.value = ReaderSettingsState(size, "当前字号：$size")
            }
        }
    }

    fun select(size: Int) {
        if (size !in ReaderTextSizes.supported) return
        viewModelScope.launch {
            mutex.withLock {
                val success = withContext(Dispatchers.IO) { preferences().edit().putInt("size_pt", size).commit() }
                mutable.value = if (success) ReaderSettingsState(size, "已设置为 $size 号字")
                    else mutable.value.copy(status = "保存失败，请重新选择", failed = true)
            }
        }
    }

    private fun preferences() = getApplication<Application>().getSharedPreferences("reader", 0)
}
