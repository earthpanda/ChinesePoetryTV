package com.chinesepoetry.tv

import android.app.Application
import com.chinesepoetry.tv.data.PoetryRepository
import com.chinesepoetry.tv.data.UserLibrary
import com.chinesepoetry.tv.data.FlyingRepository
import com.chinesepoetry.tv.audio.PoetryAudio
import com.chinesepoetry.tv.data.HomeContentRepository
import com.chinesepoetry.tv.update.PoetryUpdates

class PoetryApplication : Application() {
    lateinit var audio: PoetryAudio
        private set
    override fun onCreate() {
        super.onCreate()
        audio = PoetryAudio(this)
        PoetryUpdates(this)
    }
    val flyingContent by lazy { FlyingRepository(applicationContext) }
    val repository by lazy { PoetryRepository(applicationContext,flyingContent) }
    val homeContent by lazy { HomeContentRepository(applicationContext,repository) }
    val userLibrary by lazy { UserLibrary(applicationContext) }
}
