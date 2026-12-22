package com.chinesepoetry.tv.content

import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import com.chinesepoetry.tv.PoetryApplication
import com.chinesepoetry.tv.R
import com.chinesepoetry.tv.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class HomeContentService: Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private var request: Job?=null
    @Volatile private var generation=0
    private val endpoint by lazy { Messenger(Handler(Looper.getMainLooper()) { message ->
        if(message.what!=1 || message.replyTo==null || message.data.getInt("protocolMajor")!=1) return@Handler true
        val component=ComponentName.unflattenFromString(message.data.getString("component").orEmpty())
        if(component!=ComponentName(this,MainActivity::class.java)) return@Handler true
        val callback=message.replyTo
        val token=message.arg1
        val grid=message.data.getBoolean("mediaGrid",false)
        val current=++generation
        request?.cancel()
        request=scope.launch {
            try {
                val deck=(application as PoetryApplication).homeContent.deck()
                val items=JSONArray()
                for(card in if(grid) deck.cards else deck.cards.take(6)) {
                    items.put(JSONObject().put("id",card.id).put("title",card.title.take(80))
                        .put("subtitle",card.subtitle.take(160)).put("group",card.group.take(24))
                        .put("image",resource(card.image)).put("showCaption",true).put("imageAsBackground",true)
                        .put("activity",ComponentName(this@HomeContentService,MainActivity::class.java).flattenToShortString())
                        .put("actionId",card.actionId))
                }
                val json=JSONObject().put("protocolMajor",1).put("snapshotId","poetry-${deck.day}-art7-daily2-${if(grid) "grid" else "row"}")
                    .put("template",if(grid) "media_grid" else "media_row").put("privacy","public").put("ttlSeconds",300)
                    .put("title","一诗一世界 · 读懂千年").put("background",resource(R.drawable.home_backdrop_celadon_deeper)).put("items",items).toString()
                if(current==generation) callback.send(Message.obtain(null,2).apply {
                    arg1=token;data=Bundle().apply { putString("snapshot",json) }
                })
            } catch(cancelled: CancellationException) { throw cancelled }
            catch(_: Exception) { /* The packaged cards remain available. */ }
        }
        true
    }) }
    private fun resource(id: Int)="android.resource://$packageName/drawable/${resources.getResourceEntryName(id)}"
    override fun onBind(intent: Intent?): IBinder=endpoint.binder
    override fun onUnbind(intent: Intent?): Boolean { generation++;request?.cancel();return false }
    override fun onDestroy() { scope.cancel();super.onDestroy() }
}
