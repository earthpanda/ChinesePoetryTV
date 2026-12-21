package com.chinesepoetry.tv.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.text.TextUtils
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.core.graphics.ColorUtils
import android.view.animation.DecelerateInterpolator
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.bumptech.glide.signature.ObjectKey

data class HomeTile(val id: String, val title: String, val subtitle: String, val kind: String,
                    val art: String? = null, val tone: Int = 0)

internal fun Context.dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()
internal fun Context.learningWidth(): Int {
    val slot=(resources.configuration.screenWidthDp-72-6-4*14)/5
    val scaled=(slot*.85f).toInt().coerceAtLeast(100)
    return scaled-scaled%2
}
internal fun Context.learningImageHeight() = (learningWidth() * 1.5f).toInt()
internal fun Context.learningHeight() = learningImageHeight() + 86

internal fun View.updatePoetryFocus(animate: Boolean = true) {
    animate().cancel()
    var ancestor = parent
    while (ancestor != null && ancestor !is PoetryHorizontalGridView) ancestor = ancestor.parent
    val suppressed = (ancestor as? PoetryHorizontalGridView)?.suppressScale == true
    val scale = if (hasFocus() && !suppressed) 1.04f else 1f
    if (animate && !suppressed) {
        animate().scaleX(scale).scaleY(scale)
            .setDuration(150).setInterpolator(DecelerateInterpolator()).start()
    } else {
        scaleX = scale; scaleY = scale
    }
}

class HomeCardAdapter(private val open: (HomeTile) -> Unit) : ListAdapter<HomeTile, HomeCardAdapter.Holder>(Diff) {
    private val stableIds = mutableMapOf<String, Long>()
    private var nextId = 0L
    private var highlightQuery = ""
    private val prepared=ArrayDeque<Holder>()
    fun prepareNext(parent: ViewGroup, target: Int, height: Int): Boolean {
        val index=prepared.size
        if(index>=minOf(target,itemCount)) return false
        val holder=createCard(parent)
        onBindViewHolder(holder,index)
        val width=holder.card.layoutParams.width
        holder.card.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
        holder.card.layout(0,0,width,height)
        prepared.addLast(holder)
        return true
    }
    fun setHighlightQuery(value: String) {
        if(highlightQuery==value) return
        highlightQuery=value
        notifyItemRangeChanged(0,itemCount,"highlight")
    }
    init { setHasStableIds(true); stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }
    override fun getItemId(position: Int) = stableIds.getOrPut(getItem(position).id) { nextId++ }
    class Holder(val card: FrameLayout, val image: ImageView, val title: TextView, val subtitle: TextView) : RecyclerView.ViewHolder(card) {
        var boundItem: HomeTile?=null
        var boundQuery=""
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        return if(prepared.isNotEmpty()) prepared.removeFirst() else createCard(parent)
    }

    private fun createCard(parent: ViewGroup): Holder {
        val c = parent.context
        val card = trace("Poetry.create.container") { FrameLayout(c) }.apply {
            layoutParams = RecyclerView.LayoutParams(c.dp(152), ViewGroup.LayoutParams.MATCH_PARENT)
            isFocusable = true; isFocusableInTouchMode = true; isClickable = true
            clipToOutline = true
        }
        val image = trace("Poetry.create.image") { ImageView(c) }.apply { id=View.generateViewId(); scaleType = ImageView.ScaleType.CENTER_CROP; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        val title = trace("Poetry.create.title") { CardTextView(c) }.apply {
            id=View.generateViewId(); gravity=Gravity.CENTER; typeface=TITLE_TYPEFACE
            setSingleLine(true); ellipsize=TextUtils.TruncateAt.END; isDuplicateParentStateEnabled=true
        }
        val subtitle = trace("Poetry.create.subtitle") { CardTextView(c) }.apply {
            id=View.generateViewId(); gravity=Gravity.CENTER; textSize=11f
            setTextColor(Color.rgb(155,140,114)); setSingleLine(true); ellipsize=TextUtils.TruncateAt.END
        }
        card.addView(image); card.addView(title); card.addView(subtitle)
        val holder = Holder(card, image, title, subtitle)
        card.setOnFocusChangeListener { view, _ -> view.updatePoetryFocus() }
        card.setOnClickListener { val i = holder.bindingAdapterPosition; if (i != RecyclerView.NO_POSITION) open(getItem(i)) }
        return holder
    }

    override fun onBindViewHolder(h: Holder, position: Int) {
        val item = getItem(position); val c = h.card.context
        if(h.boundItem==item && h.boundQuery==highlightQuery) return
        val previous=h.boundItem
        val configure=previous?.kind!=item.kind
        val author = item.kind == "poet"; val learning = item.kind == "stage" || item.kind == "chain"
        val flying = item.kind == "flying"
        if(configure) {
            h.title.setSingleLine(!author)
            h.card.layoutParams.width = c.dp(if (author) 118 else if (flying) 100 else if (learning) c.learningWidth() else 168)
            (h.card.layoutParams as RecyclerView.LayoutParams).marginEnd=0
            h.card.clipToOutline=!learning
            h.card.foreground = if(flying) null else FocusBorder(c.resources.displayMetrics.density, item.kind == "theme")
            h.title.gravity=Gravity.CENTER
            h.subtitle.gravity=Gravity.CENTER
            h.title.textSize = if (flying) 30f else if (author) 23f else 19f
            h.title.setTextColor(if(flying) FLYING_TEXT_COLORS else ColorStateList.valueOf(Color.parseColor(if (!author && !learning) "#FFF9EA" else "#605641")))
            h.title.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                c.dp(if (flying) 68 else if (author) 128 else 36),
                if(flying || author || item.kind=="theme") Gravity.CENTER else Gravity.BOTTOM).apply {
                bottomMargin=c.dp(if(author) 16 else if(learning) 32 else 0)
            }
            h.subtitle.visibility=if(flying) View.GONE else View.VISIBLE
            h.subtitle.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,c.dp(22),Gravity.BOTTOM).apply {
                bottomMargin=c.dp(if(author) 16 else 6)
            }
            h.subtitle.setTextColor(Color.parseColor(if (item.kind == "theme") "#E2DED0" else "#A19279"))
            val imageHeight=if(learning) c.learningImageHeight() else 136
            h.image.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,c.dp(imageHeight),Gravity.TOP)
        }
        if(configure || previous?.tone!=item.tone) {
            h.card.background = if(learning) android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
                else PoetryPattern(item.tone, flying, author, highlightOnFocus = item.kind == "theme")
        }
        h.card.contentDescription = "${item.title}，${item.subtitle}"
        if(!TextUtils.equals(h.subtitle.text,item.subtitle)) h.subtitle.text = item.subtitle
        h.image.visibility = if (item.art != null) View.VISIBLE else View.GONE
        if (item.art != null && (previous?.art!=item.art || configure)) {
            val imageWidth=if(learning) c.learningWidth() else 168
            val imageHeight=if(learning) c.learningImageHeight() else 136
            var request = Glide.with(h.image).load("file:///android_asset/art/${item.art}.webp")
                .signature(ObjectKey("poetry-original-covers-20261221-v1"))
            request = if (author) request.circleCrop() else request.transform(CenterCrop(),RoundedCorners(c.dp(12)))
            request.override(c.dp(imageWidth),c.dp(imageHeight)).into(h.image)
        } else if(item.art==null && previous?.art!=null) Glide.with(h.image).clear(h.image)
        if (author && item.art == null) {
            h.title.maxLines=4
            val size=if(item.title.length<=4) 23f else 15f
            if(h.title.textSize!=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,size,c.resources.displayMetrics)) h.title.textSize=size
        } else {
            h.title.maxLines=1
        }
        val text=highlightedText(item.title,highlightQuery,author && item.art==null && item.title.length<=4)
        if(!TextUtils.equals(h.title.text,text) || h.boundQuery!=highlightQuery) h.title.text=text
        h.boundItem=item; h.boundQuery=highlightQuery
        h.card.updatePoetryFocus(animate = false)
    }

    override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
        if(payloads.isNotEmpty() && payloads.all { it=="highlight" }) {
            val item=getItem(position)
            holder.title.text=highlightedText(item.title,highlightQuery,item.kind=="poet" && item.art==null && item.title.length<=4)
            holder.boundQuery=highlightQuery
        } else onBindViewHolder(holder,position)
    }

    override fun onViewRecycled(holder: Holder) {
        holder.card.animate().cancel()
        holder.card.scaleX=1f; holder.card.scaleY=1f; holder.card.translationZ=0f
        Glide.with(holder.image).clear(holder.image)
        holder.boundItem=null
    }
    companion object {
        private val TITLE_TYPEFACE=Typeface.create("serif",Typeface.NORMAL)
        private val FLYING_TEXT_COLORS=ColorStateList.valueOf(Color.rgb(143,98,45))
    }
    private object Diff : DiffUtil.ItemCallback<HomeTile>() {
        override fun areItemsTheSame(a: HomeTile,b: HomeTile) = a.id == b.id
        override fun areContentsTheSame(a: HomeTile,b: HomeTile) = a == b
    }
}

private inline fun <T> trace(name: String,block: () -> T): T {
    android.os.Trace.beginSection(name)
    try { return block() } finally { android.os.Trace.endSection() }
}

@android.annotation.SuppressLint("AppCompatCustomView")
private class CardTextView(context: Context): TextView(context) {
    override fun onMeasure(widthMeasureSpec: Int,heightMeasureSpec: Int) = trace("Poetry.text.measure") {
        super.onMeasure(widthMeasureSpec,heightMeasureSpec)
    }
}

/** Small vector ornaments stay crisp at television resolution without bitmap allocation. */
class PoetryPattern(private val tone: Int, private val plaque: Boolean, private val portrait: Boolean,
                    private val plain: Boolean = false, private val highlightOnFocus: Boolean = false) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val color=PALETTE[((tone % PALETTE.size) + PALETTE.size) % PALETTE.size]
    private var plaquePaths = emptyList<Path>()
    private var wavePaths = emptyList<Path>()
    override fun isStateful()=plaque || highlightOnFocus
    override fun onStateChange(state: IntArray): Boolean { if(!isStateful) return false; invalidateSelf(); return true }
    override fun onBoundsChange(bounds: Rect) {
        val w=bounds.width().toFloat(); val h=bounds.height().toFloat()
        if (plaque) plaquePaths=List(2) { index ->
            val inset=if(index==0) 12f else 19f
            Path().apply { moveTo(inset+12,inset); lineTo(w-inset-12,inset); lineTo(w-inset,inset+12); lineTo(w-inset,h-inset-12); lineTo(w-inset-12,h-inset); lineTo(inset+12,h-inset); lineTo(inset,h-inset-12); lineTo(inset,inset+12); close() }
        }
        else if(!portrait && !plain) wavePaths=List(6) { row ->
            val y=h*.32f+row*h*.13f
            Path().apply { moveTo(-w*.1f,y); cubicTo(w*.25f,y-h*.3f,w*.55f,y+h*.24f,w*1.1f,y-h*.14f) }
        }
    }
    override fun draw(canvas: Canvas) {
        val w=bounds.width().toFloat(); val h=bounds.height().toFloat()
        val focused=state.contains(android.R.attr.state_focused)
        paint.style=Paint.Style.FILL; paint.color=if (plaque || portrait || plain) Color.rgb(251,247,236)
            else if (highlightOnFocus && state.contains(android.R.attr.state_focused)) ColorUtils.blendARGB(color, Color.WHITE, .08f) else color
        if(!plaque) canvas.drawRoundRect(0f,0f,w,h,12f,12f,paint)
        if (plaque) {
            paint.strokeWidth=if(focused) 2.5f else 1.5f
            for (path in plaquePaths) {
                paint.color=if(focused) Color.rgb(175,124,61) else Color.rgb(220,207,185)
                paint.style=Paint.Style.STROKE
                canvas.drawPath(path,paint)
            }
            paint.style=Paint.Style.FILL; paint.color=if(focused) Color.rgb(187,141,116) else Color.rgb(217,193,178)
            canvas.save(); canvas.rotate(45f,w/2,12f); canvas.drawRect(w/2-5,7f,w/2+5,17f,paint); canvas.restore()
        } else if (portrait) {
            paint.color=Color.rgb(222,210,185); paint.style=Paint.Style.STROKE; paint.strokeWidth=1.4f
            canvas.drawRoundRect(9f,9f,w-9f,h-9f,7f,7f,paint)
            paint.color=color; paint.alpha=38; paint.strokeWidth=2f
            for(i in 0..3) { val x=w*(.12f+i*.045f); canvas.drawLine(x,h*.22f,x+w*.18f,h*.84f,paint) }
            paint.alpha=255; paint.style=Paint.Style.FILL; paint.color=Color.rgb(174,113,88)
            canvas.drawRoundRect(w*.77f,h*.1f,w*.87f,h*.16f,2f,2f,paint)
        } else if(!plain) {
            paint.color=0x18FFF8DA; paint.style=Paint.Style.STROKE; paint.strokeWidth=1.5f
            for (path in wavePaths) {
                canvas.drawPath(path,paint)
            }
            paint.style=Paint.Style.FILL; paint.color=0x16FFF8DA; canvas.drawCircle(w*.85f,h*.16f,w*.24f,paint)
        }
    }
    override fun getOutline(outline: Outline) { outline.setRoundRect(bounds,12f) }
    override fun setAlpha(alpha: Int) { paint.alpha=alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter=filter }
    @Deprecated("Drawable opacity") override fun getOpacity()=PixelFormat.TRANSLUCENT
    companion object {
        private val PALETTE = intArrayOf(0xFF7D9486.toInt(),0xFFB29A74.toInt(),0xFFB17865.toInt(),0xFF778C9C.toInt(),0xFF667F77.toInt(),0xFF8D8492.toInt())
    }
}

class FocusBorder(private val density: Float, private val subtle: Boolean = false) : Drawable() {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE; color=Color.rgb(164,123,63); strokeWidth=3*density }
    override fun isStateful()=true
    override fun onStateChange(state: IntArray): Boolean { invalidateSelf(); return true }
    override fun draw(canvas: Canvas) {
        if (!state.contains(android.R.attr.state_focused)) return
        paint.color=Color.rgb(164,123,63); paint.strokeWidth=(if(subtle) 2 else 3)*density
        val pad=2*density
        canvas.drawRoundRect(pad,pad,bounds.width()-pad,bounds.height()-pad,8*density,8*density,paint)
    }
    override fun setAlpha(alpha: Int) { paint.alpha=alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter=filter }
    @Deprecated("Drawable opacity") override fun getOpacity()=PixelFormat.TRANSLUCENT
}
