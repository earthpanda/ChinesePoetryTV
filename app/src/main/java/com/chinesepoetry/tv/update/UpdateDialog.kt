package com.chinesepoetry.tv.update

import com.chinesepoetry.tv.ui.pt
import com.chinesepoetry.tv.ui.textSizePt

import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.res.ColorStateList
import android.text.TextUtils
import android.view.KeyEvent
import com.chinesepoetry.tv.R
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

internal class UpdateDialog(
    private val activity: Activity,
    private val scope: CoroutineScope,
    private val release: AvailableRelease,
    private val onDismiss: () -> Unit,
) {
    private val status = TextView(activity).apply {
        text = "发现新版本 ${release.versionName}"
        textSizePt = 36f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(0xFF62553D.toInt())
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    private val detail = TextView(activity).apply {
        text = "安装包大小 ${formatSize(release.size)}"
        textSizePt = 24f
        setTextColor(0xFF998567.toInt())
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    private val progress = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        visibility = View.GONE
        progressTintList = ColorStateList.valueOf(0xFF568B80.toInt())
        progressBackgroundTintList = ColorStateList.valueOf(0xFFD9D1BE.toInt())
    }
    private val dialog: AlertDialog
    private var job: Job? = null
    private var readyFile: File? = null
    val isShowing get() = dialog.isShowing

    init {
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.pt(42), activity.pt(36), activity.pt(42), activity.pt(12))
            addView(status)
            addView(detail, LinearLayout.LayoutParams(-1, -2).apply { topMargin = activity.pt(18) })
            addView(progress, LinearLayout.LayoutParams(-1, activity.pt(12)).apply { topMargin = activity.pt(27) })
        }
        dialog = AlertDialog.Builder(activity).setView(body)
            .setPositiveButton("立即更新", null)
            .setNegativeButton("取消") { _, _ -> }
            .create()
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnDismissListener { job?.cancel(); onDismiss() }
    }

    fun show() {
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawable(GradientDrawable().apply {
                setColor(0xFFF3EDE1.toInt()); cornerRadius = activity.pt(27).toFloat()
            })
            dialog.window?.setLayout(minOf(activity.pt(840), (activity.resources.displayMetrics.widthPixels * .85).toInt()), -2)
            val buttons = listOf(dialog.getButton(DialogInterface.BUTTON_NEGATIVE),dialog.getButton(DialogInterface.BUTTON_POSITIVE))
            buttons.forEachIndexed { index, item ->
                item.setTextColor(0xFF62553D.toInt())
                item.setBackgroundResource(R.drawable.focus_surface)
                item.textSizePt = 27f
                item.minWidth = activity.pt(198)
                item.isAllCaps = false
                item.isSingleLine = true
                item.elevation = 0f
                item.stateListAnimator = null
                (item.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.let { it.marginStart=activity.pt(15);item.layoutParams=it }
                item.nextFocusLeftId = buttons[(index-1).coerceAtLeast(0)].id
                item.nextFocusRightId = buttons[(index+1).coerceAtMost(buttons.lastIndex)].id
                item.setOnKeyListener { _, key, event ->
                    if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        if (event.action == KeyEvent.ACTION_DOWN) {
                            val target=buttons[(index+if(key==KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1).coerceIn(buttons.indices)]
                            if(target.isEnabled) target.requestFocus()
                        }
                        true
                    } else false
                }
            }
            val button = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
            button.isFocusable = true
            button.isFocusableInTouchMode = true
            button.setOnClickListener { if (readyFile == null) download() else install() }
            button.requestFocus()
            button.post { if (dialog.isShowing) button.requestFocus() }
        }
        dialog.show()
    }

    private fun download() {
        val button = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
        button.isEnabled = false
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).requestFocus()
        status.text = "正在下载 ${release.versionName}"
        detail.text = "0%"
        progress.progress = 0
        progress.visibility = View.VISIBLE
        job = scope.launch {
            try {
                val file = UpdatePackage.download(activity, release) { downloaded, total ->
                    activity.runOnUiThread {
                        if (dialog.isShowing) {
                            val percent = (downloaded * 100 / total).toInt().coerceIn(0, 100)
                            progress.progress = percent
                            detail.text = "$percent% · ${formatSize(downloaded)} / ${formatSize(total)}"
                        }
                    }
                }
                readyFile = file
                status.text = "下载完成"
                detail.text = "请确认安装更新"
                progress.visibility = View.GONE
                button.text = "安装"
                button.isEnabled = true
                button.requestFocus()
                install()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("AppUpdate", "下载更新失败", error)
                if (dialog.isShowing) {
                    status.text = "下载失败"
                    detail.text = "请检查网络后重新下载"
                    progress.visibility = View.GONE
                    button.text = "重新下载"
                    button.isEnabled = true
                    button.requestFocus()
                }
            }
        }
    }

    private fun install() {
        val file = readyFile ?: return
        val button = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
        button.isEnabled = false
        status.text = "正在检查安装包"
        detail.text = "请稍候…"
        job = scope.launch {
            try {
                withContext(Dispatchers.IO) { UpdatePackage.verify(activity, file, release) }
                if (!dialog.isShowing) return@launch
                if (!UpdatePackage.requestInstallPermission(activity)) {
                    status.text = "允许安装应用"
                    detail.text = "请在系统设置中允许安装，返回后点击安装"
                } else {
                    UpdatePackage.install(activity, file)
                    status.text = "请确认安装"
                    detail.text = "请在系统安装界面完成更新"
                }
                button.text = "安装"
                button.isEnabled = true
                button.requestFocus()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("AppUpdate", "安装更新失败", error)
                if (dialog.isShowing) {
                    readyFile = null
                    status.text = "无法安装"
                    detail.text = "请重新下载后重试"
                    button.text = "重新下载"
                    button.isEnabled = true
                    button.requestFocus()
                }
            }
        }
    }

    private fun formatSize(bytes: Long) = String.format(Locale.ROOT, "%.1f MB", bytes / 1024.0 / 1024.0)
}
