package com.chinesepoetry.tv.data

import android.content.Context
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** User choices are separate from the replaceable bundled content database. */
class UserLibrary(context: Context) {
    private val appContext=context.applicationContext
    private val preferences by lazy { appContext.getSharedPreferences("library",Context.MODE_PRIVATE) }
    private val mutex=Mutex()
    private val mutableFavorites=MutableStateFlow<List<String>?>(null)
    val favoriteIds=mutableFavorites.asStateFlow()
    private val mutableRecent=MutableStateFlow<List<String>?>(null)
    val recentHistory=mutableRecent.asStateFlow()

    private fun readFavorites()=preferences.getString("favorites","").orEmpty()
        .split('|').filter { it.isNotBlank() }.distinct()

    suspend fun loadFavorites(): List<String> = withContext(Dispatchers.IO) {
        mutex.withLock {
            mutableFavorites.value ?: readFavorites().also { mutableFavorites.value=it }
        }
    }

    suspend fun toggleFavorite(id: String) = withContext(Dispatchers.IO) {
        require(id.isNotBlank())
        mutex.withLock {
            val before=mutableFavorites.value ?: readFavorites()
            val after=if(id in before) before.filterNot { it==id } else listOf(id)+before
            if(!preferences.edit().putString("favorites",after.joinToString("|")).commit()) {
                throw IOException("Unable to save favorite")
            }
            mutableFavorites.value=after
        }
    }

    suspend fun setFavorite(id: String, selected: Boolean) = withContext(Dispatchers.IO) {
        require(id.isNotBlank())
        mutex.withLock {
            val before=mutableFavorites.value ?: readFavorites()
            val after=if(selected) listOf(id)+before.filterNot { it==id } else before.filterNot { it==id }
            if(!preferences.edit().putString("favorites",after.joinToString("|")).commit()) throw IOException("Unable to save favorite")
            mutableFavorites.value=after
        }
    }

    private fun readRecent()=preferences.getString("recent","").orEmpty().split('|').filter { it.isNotBlank() }.distinct()

    suspend fun recentIds(): List<String> = withContext(Dispatchers.IO) {
        mutex.withLock { mutableRecent.value ?: readRecent().also { mutableRecent.value=it } }
    }

    suspend fun recordRead(id: String) = withContext(Dispatchers.IO) {
        require(id.isNotBlank())
        mutex.withLock {
            val after=(listOf(id)+(mutableRecent.value ?: readRecent()).filterNot { it==id }).take(30)
            if(!preferences.edit().putString("recent",after.joinToString("|")).commit()) throw IOException("Unable to save reading history")
            mutableRecent.value=after
        }
    }

    suspend fun removeRecent(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val after=(mutableRecent.value ?: readRecent()).filterNot { it==id }
            if(!preferences.edit().putString("recent",after.joinToString("|")).commit()) throw IOException("Unable to remove reading history")
            mutableRecent.value=after
        }
    }
}
