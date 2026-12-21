package com.chinesepoetry.tv.audio

import android.app.Activity
import android.app.Application
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.chinesepoetry.tv.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class AudioSettings(val music: Boolean = true, val effects: Boolean = true,
                         val ready: Boolean = false, val error: String = "")

/** One player for the application: navigation does not restart the music. */
class PoetryAudio(private val application: Application) : Application.ActivityLifecycleCallbacks {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val audioManager = application.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val preferencesMutex = Mutex()
    private val mutable = MutableStateFlow(AudioSettings())
    val settings = mutable.asStateFlow()
    private var started = 0
    private var foreground = false
    private var focusHeld = false
    private var focusBlocked = false
    private var ducked = false
    private var player: MediaPlayer? = null
    private var prepared = false
    private var pool: SoundPool? = null
    private var poolLoading = false
    private val loadedSounds = mutableSetOf<Int>()
    private var correctSound = 0
    private var incorrectSound = 0
    private val musicAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> { focusHeld = true; focusBlocked = false; ducked = false }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> ducked = true
            else -> { focusHeld = false; focusBlocked = true; pool?.autoPause() }
        }
        syncPlayback()
    }
    private val focusRequest by lazy {
        if (Build.VERSION.SDK_INT >= 26) AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(musicAttributes).setOnAudioFocusChangeListener(focusListener, handler).build() else null
    }
    private val backgroundPause = Runnable {
        if (started == 0) {
            foreground = false
            syncPlayback()
            pool?.autoPause()
        }
    }

    init {
        application.registerActivityLifecycleCallbacks(this)
        scope.launch {
            preferencesMutex.withLock {
                mutable.value = withContext(Dispatchers.IO) {
                    val prefs = application.getSharedPreferences("audio", Context.MODE_PRIVATE)
                    AudioSettings(prefs.getBoolean("music", true), prefs.getBoolean("effects", true), ready = true)
                }
            }
            syncPlayback()
        }
    }

    fun setMusic(enabled: Boolean) = save("music", enabled)
    fun setEffects(enabled: Boolean) = save("effects", enabled)

    private fun save(key: String, enabled: Boolean) {
        scope.launch {
            preferencesMutex.withLock {
                val saved = withContext(Dispatchers.IO) {
                    application.getSharedPreferences("audio", Context.MODE_PRIVATE).edit().putBoolean(key, enabled).commit()
                }
                mutable.value = if (!saved) mutable.value.copy(error = "声音设置保存失败，请重试")
                    else if (key == "music") mutable.value.copy(music = enabled, error = "")
                    else mutable.value.copy(effects = enabled, error = "")
            }
            syncPlayback()
        }
    }

    fun feedback(correct: Boolean) {
        if (!foreground || !mutable.value.ready || !mutable.value.effects || !focusHeld || focusBlocked) return
        val sound = if (correct) correctSound else incorrectSound
        if (sound !in loadedSounds) return
        val volume = if (ducked) .25f else .85f
        val stream = pool?.play(sound, volume, volume, 1, 0, 1f) ?: 0
        if (stream != 0) Log.i("PoetryAudio", "Played ${if (correct) "correct" else "incorrect"} feedback")
    }

    private fun syncPlayback() {
        if (!mutable.value.ready) return
        val wanted = foreground && (mutable.value.music || mutable.value.effects)
        if (!wanted) {
            if (prepared && player?.isPlaying == true) player?.pause()
            abandonFocus()
            return
        }
        if (!focusHeld && !focusBlocked) focusHeld = requestFocus()
        if (mutable.value.effects) ensureSounds()
        if (mutable.value.music) ensureMusic()
        if (!prepared) return
        player?.setVolume(if (ducked) .06f else .24f, if (ducked) .06f else .24f)
        if (mutable.value.music && focusHeld && !focusBlocked) {
            if (player?.isPlaying == false) { player?.start(); Log.d("PoetryAudio", "Music playing") }
        } else if (player?.isPlaying == true) player?.pause()
    }

    private fun ensureMusic() {
        if (player != null) return
        val music = MediaPlayer()
        player = music
        music.setAudioAttributes(musicAttributes)
        music.isLooping = true
        music.setVolume(.24f, .24f)
        music.setOnPreparedListener {
            if (player === it) { prepared = true; syncPlayback() }
        }
        music.setOnErrorListener { failed, what, extra ->
            Log.w("PoetryAudio", "Music playback error: $what/$extra")
            if (player === failed) { player = null; prepared = false }
            failed.release()
            true
        }
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    application.resources.openRawResourceFd(R.raw.bgm_reading).use { file ->
                        music.setDataSource(file.fileDescriptor, file.startOffset, file.length)
                    }
                }
                if (player === music) music.prepareAsync()
            } catch (error: Exception) {
                Log.w("PoetryAudio", "Music could not be prepared", error)
                if (player === music) { player = null; prepared = false; music.release() }
            }
        }
    }

    private fun ensureSounds() {
        if (pool != null || poolLoading) return
        poolLoading = true
        scope.launch {
            val sounds = withContext(Dispatchers.Default) {
                SoundPool.Builder().setMaxStreams(2).setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
            }
            pool = sounds; poolLoading = false
            sounds.setOnLoadCompleteListener { _, id, status ->
                handler.post { if (status == 0) loadedSounds.add(id) }
            }
            correctSound = sounds.load(application, R.raw.answer_correct, 1)
            incorrectSound = sounds.load(application, R.raw.answer_incorrect, 1)
        }
    }

    @Suppress("DEPRECATION")
    private fun requestFocus(): Boolean = if (Build.VERSION.SDK_INT >= 26)
        audioManager.requestAudioFocus(requireNotNull(focusRequest)) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    else audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED

    @Suppress("DEPRECATION")
    private fun abandonFocus() {
        if (focusHeld || focusBlocked) {
            if (Build.VERSION.SDK_INT >= 26) audioManager.abandonAudioFocusRequest(requireNotNull(focusRequest))
            else audioManager.abandonAudioFocus(focusListener)
        }
        focusHeld = false; focusBlocked = false; ducked = false
    }

    override fun onActivityStarted(activity: Activity) {
        started++; handler.removeCallbacks(backgroundPause)
        if (!foreground) { foreground = true; focusBlocked = false }
        syncPlayback()
    }
    override fun onActivityResumed(activity: Activity) { syncPlayback() }
    override fun onActivityStopped(activity: Activity) { started--; if (started == 0) handler.postDelayed(backgroundPause, 400L) }
    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
