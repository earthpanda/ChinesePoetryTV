package com.chinesepoetry.tv.update

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Checks once on each foreground visit, including visits that open a poem directly. */
class PoetryUpdates(application: Application) : Application.ActivityLifecycleCallbacks {
    private var started = 0
    private var pending = true

    init {
        application.registerActivityLifecycleCallbacks(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            AppUpdater.cleanupInstalled(application)
        }
    }

    override fun onActivityStarted(activity: Activity) { started++ }

    override fun onActivityResumed(activity: Activity) {
        if (pending && activity is ComponentActivity && !activity.isFinishing) {
            pending = false
            AppUpdater.checkAndPrompt(activity, activity.lifecycleScope, REPOSITORY, interactive = false)
        }
    }

    override fun onActivityStopped(activity: Activity) {
        started = (started - 1).coerceAtLeast(0)
        if (started == 0 && !activity.isChangingConfigurations) pending = true
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    companion object {
        const val REPOSITORY = "earthpanda/ChinesePoetryTV"
    }
}
