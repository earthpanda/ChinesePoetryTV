package com.chinesepoetry.tv.ui

import android.app.Dialog
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.chinesepoetry.tv.PoetryApplication
import com.chinesepoetry.tv.R
import com.chinesepoetry.tv.databinding.DialogLibraryItemBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

data class LibraryMenuTarget(val anchor: View,val row: CardRow,val position: Int)

class LibraryItemMenu(private val activity: AppCompatActivity) : DefaultLifecycleObserver {
    private val library=(activity.application as PoetryApplication).userLibrary
    private var opening: Job?=null
    private var popup: Dialog?=null
    init { activity.lifecycle.addObserver(this) }

    fun handle(event: KeyEvent,target: ()->LibraryMenuTarget?,history: Boolean,onChanged: (LibraryMenuTarget)->Unit): Boolean {
        if(event.keyCode!=KeyEvent.KEYCODE_MENU) return false
        val selected=target() ?: return false
        if(event.action==KeyEvent.ACTION_UP && !event.isCanceled && popup==null && opening?.isActive!=true) {
            opening=activity.lifecycleScope.launch {
                try {
                    val saved=selected.row.id in library.loadFavorites()
                    val current=target()
                    if(activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && current!=null && current.anchor===selected.anchor && current.row.id==selected.row.id)
                        show(selected,saved,history,onChanged)
                } catch(cancelled: CancellationException) { throw cancelled }
                catch(_: Exception) { error() }
            }
        }
        return true
    }

    private fun show(target: LibraryMenuTarget,saved: Boolean,history: Boolean,onChanged: (LibraryMenuTarget)->Unit) {
        val dialog=Dialog(activity,android.R.style.Theme_Material_Dialog_NoActionBar)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val view=DialogLibraryItemBinding.inflate(activity.layoutInflater)
        view.menuTitle.text=target.row.title
        view.menuFavorite.setText(if(saved) R.string.remove_favorite else R.string.add_favorite)
        val icon=activity.getDrawable(if(saved) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline)
        icon?.setBounds(0,0,activity.pt(36),activity.pt(36))
        view.menuFavorite.setCompoundDrawablesRelative(icon,null,null,null)
        view.menuRemoveHistory.isVisible=history
        view.menuFavorite.setOnClickListener {
            view.menuFavorite.isClickable=false; view.menuRemoveHistory.isClickable=false
            activity.lifecycleScope.launch {
                try {
                    library.setFavorite(target.row.id,!saved)
                    dialog.dismiss(); onChanged(target)
                } catch(cancelled: CancellationException) { throw cancelled }
                catch(_: Exception) { view.menuFavorite.isClickable=true; view.menuRemoveHistory.isClickable=true; error() }
            }
        }
        view.menuRemoveHistory.setOnClickListener {
            dialog.dismiss()
            val confirm=AlertDialog.Builder(activity).setTitle("移除阅读记录")
                .setMessage("移除《${target.row.title}》的阅读记录？")
                .setNegativeButton("取消",null).setPositiveButton("移除") { _,_ ->
                    activity.lifecycleScope.launch {
                        try { library.removeRecent(target.row.id); onChanged(target) }
                        catch(cancelled: CancellationException) { throw cancelled }
                        catch(_: Exception) { error() }
                    }
                }.create()
            popup=confirm
            confirm.setOnDismissListener { if(popup===confirm) popup=null }
            confirm.show()
            confirm.window?.setBackgroundDrawableResource(R.drawable.library_menu_surface)
        }
        dialog.setContentView(view.root)
        dialog.setOnDismissListener { if(popup===dialog) popup=null }
        dialog.setOnKeyListener { _,code,key ->
            if(code==KeyEvent.KEYCODE_MENU) { if(key.action==KeyEvent.ACTION_UP && !key.isCanceled) dialog.dismiss(); true } else false
        }
        popup=dialog
        dialog.show()
        val frame=Rect().also { target.anchor.getWindowVisibleDisplayFrame(it) }
        val anchor=Rect().also { target.anchor.getGlobalVisibleRect(it) }
        val margin=activity.pt(30)
        val width=minOf(activity.pt(540),frame.width()-margin*2).coerceAtLeast(1)
        view.root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec((frame.height()-margin*2).coerceAtLeast(1),View.MeasureSpec.AT_MOST))
        val height=view.root.measuredHeight
        val left=(anchor.centerX()-width/2).coerceIn(frame.left+margin,(frame.right-width-margin).coerceAtLeast(frame.left+margin))
        val below=anchor.bottom+margin
        val top=(if(below+height<=frame.bottom-margin) below else anchor.top-height-margin)
            .coerceIn(frame.top+margin,(frame.bottom-height-margin).coerceAtLeast(frame.top+margin))
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes=attributes.apply { gravity=Gravity.TOP or Gravity.LEFT; x=left-frame.left; y=top-frame.top; this.width=width; this.height=height; dimAmount=.18f }
        }
        view.menuFavorite.requestFocus()
    }

    private fun error() { Toast.makeText(activity,"操作失败，请重试",Toast.LENGTH_SHORT).show() }
    override fun onStop(owner: LifecycleOwner) { opening?.cancel(); popup?.dismiss() }
}
