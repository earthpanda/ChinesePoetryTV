package com.chinesepoetry.tv.ui

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.FrameLayout
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.leanback.widget.ViewHolderTask
import com.chinesepoetry.tv.R

sealed class PoetryResultRow(val key: String) {
    data class Heading(val label: String): PoetryResultRow("heading:$label")
    data class Authors(val tiles: List<HomeTile>,val keyword: String): PoetryResultRow("authors")
    data class Poems(val cards: List<CardRow>,val keyword: String,val startIndex: Int): PoetryResultRow("works:${cards.first().id}")
    data class More(val loading: Boolean,val failed: Boolean): PoetryResultRow("more")
}

class PoetryResultsAdapter(private val openWork: (String)->Unit, private val openAuthor: (HomeTile)->Unit,
                           private val retry: ()->Unit, private val loadMore: ()->Unit = {},
                           private val showHeadings: Boolean=true,
                           private val focused: (CardRow)->Unit = {}) : ListAdapter<PoetryResultRow,RecyclerView.ViewHolder>(Diff) {
    init { stateRestorationPolicy=StateRestorationPolicy.PREVENT_WHEN_EMPTY }
    private val prepared=ArrayDeque<PoetryWorkCard>()
    private var grid: PoetryVerticalGridView?=null
    private val prewarm=object : Runnable {
        override fun run() {
            val host=grid ?: return
            if(!host.isShown || !host.isAttachedToWindow || host.windowVisibility!=View.VISIBLE || itemCount==0) return
            if(host.scrollState!=RecyclerView.SCROLL_STATE_IDLE || host.isComputingLayout ||
                android.os.SystemClock.uptimeMillis()-host.lastNavigationUptime<180L) {
                host.postDelayed(this,100); return
            }
            val pooled=host.recycledViewPool.getRecycledViewCount(2)
            if(pooled>=2) return
            var next=0
            for(i in 0 until host.childCount) next=maxOf(next,host.getChildAdapterPosition(host.getChildAt(i))+1)
            val position=(next until itemCount).firstOrNull { getItemViewType(it)==2 } ?: return
            if(prepared.size<3) {
                prepared.addLast(PoetryWorkCard(host.context))
            } else {
                val holder=createViewHolder(host,2)
                bindViewHolder(holder,position)
                holder.itemView.measure(View.MeasureSpec.makeMeasureSpec(host.width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(host.context.pt(186),View.MeasureSpec.EXACTLY))
                holder.itemView.layout(0,0,host.width,holder.itemView.measuredHeight)
                host.recycledViewPool.putRecycledView(holder)
            }
            host.postDelayed(this,32)
        }
    }
    private val scrolling=object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView,dx: Int,dy: Int) { requestMoreIfNeeded() }
        override fun onScrollStateChanged(recyclerView: RecyclerView,newState: Int) {
            grid?.removeCallbacks(prewarm)
            if(newState==RecyclerView.SCROLL_STATE_IDLE) schedulePrewarm()
        }
    }
    private fun requestMoreIfNeeded() {
        val host=grid ?: return
        val footer=currentList.lastOrNull() as? PoetryResultRow.More ?: return
        if(!host.isShown || host.windowVisibility!=View.VISIBLE || footer.loading || footer.failed) return
        var last=RecyclerView.NO_POSITION
        for(index in 0 until host.childCount) {
            val child=host.getChildAt(index)
            if(child.bottom>host.paddingTop && child.top<host.height-host.paddingBottom)
                last=maxOf(last,host.getChildAdapterPosition(child))
        }
        if(last>=itemCount-3) loadMore()
    }
    private fun schedulePrewarm() { grid?.let { it.removeCallbacks(prewarm); it.postDelayed(prewarm,180) } }
    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        grid=recyclerView as? PoetryVerticalGridView
        recyclerView.addOnScrollListener(scrolling)
    }
    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        recyclerView.removeCallbacks(prewarm); recyclerView.removeOnScrollListener(scrolling)
        prepared.clear(); grid=null
        super.onDetachedFromRecyclerView(recyclerView)
    }

    fun show(state: LibraryState, committed: ()->Unit) {
        val items=buildList {
            if(state.authors.isNotEmpty()) {
                add(PoetryResultRow.Heading("作者"))
                add(PoetryResultRow.Authors(state.authors.mapIndexed { i,it -> HomeTile(it.id,it.name,"收录 ${it.count} 篇","poet",tone=i) },state.keyword))
            }
            if(state.rows.isNotEmpty()) {
                if(showHeadings) add(PoetryResultRow.Heading("诗词"))
                addAll(state.rows.chunked(3).mapIndexed { index,rows -> PoetryResultRow.Poems(rows,state.keyword,index*3) })
            }
            if(state.hasMore || state.pageError) add(PoetryResultRow.More(state.loadingMore,state.pageError))
        }
        val ready = { committed(); schedulePrewarm(); grid?.post { requestMoreIfNeeded() }; Unit }
        if(currentList==items) ready() else submitList(items,ready)
    }

    fun workTarget(): LibraryMenuTarget? {
        val host=grid ?: return null
        val focus=host.findFocus() ?: return null
        val holder=host.findContainingViewHolder(focus) as? PoemsHolder ?: return null
        val position=holder.bindingAdapterPosition
        if(position==RecyclerView.NO_POSITION) return null
        val row=getItem(position) as? PoetryResultRow.Poems ?: return null
        val column=holder.focusedColumn()
        val work=row.cards.getOrNull(column) ?: return null
        return LibraryMenuTarget(holder.cardView(column),work,row.startIndex+column)
    }

    fun focusWork(id: String,index: Int,mayFocus: ()->Boolean) {
        val host=grid ?: return
        val rows=currentList.filterIsInstance<PoetryResultRow.Poems>()
        val total=rows.sumOf { it.cards.size }
        if(total==0) return
        val flat=rows.firstNotNullOfOrNull { row ->
            row.cards.indexOfFirst { it.id==id }.takeIf { it>=0 }?.let { row.startIndex+it }
        } ?: index.coerceIn(0,total-1)
        val row=rows.first { flat>=it.startIndex && flat<it.startIndex+it.cards.size }
        val column=flat-row.startIndex
        val position=currentList.indexOf(row)
        host.setSelectedPosition(position,object : ViewHolderTask {
            override fun run(holder: RecyclerView.ViewHolder) {
                if(mayFocus()) (holder as? PoemsHolder)?.cardView(column)?.requestFocus()
            }
        })
    }

    override fun getItemViewType(position: Int) = when(getItem(position)) {
        is PoetryResultRow.Heading -> 0
        is PoetryResultRow.Authors -> 1
        is PoetryResultRow.Poems -> 2
        is PoetryResultRow.More -> 3
    }

    override fun onCreateViewHolder(parent: ViewGroup,type: Int): RecyclerView.ViewHolder {
        val c=parent.context
        return when(type) {
            0 -> SimpleHolder(TextView(c).apply {
                setTextAppearance(R.style.PoetrySectionTitle)
                setSingleLine(true); ellipsize=android.text.TextUtils.TruncateAt.END
                gravity=android.view.Gravity.CENTER_VERTICAL
                setPadding(c.pt(24),0,c.pt(24),0)
                layoutParams=RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,c.pt(72))
            })
            1 -> AuthorsHolder(PoetryHorizontalGridView(c).apply {
                setPadding(c.pt(24),c.pt(24),c.pt(24),c.pt(24))
                isNestedScrollingEnabled=false
                layoutParams=RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,c.pt(324))
            })
            2 -> PoemsHolder(PoemRowLayout(c).apply {
                layoutParams=RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,c.pt(186))
                clipChildren=false; clipToPadding=false
                descendantFocusability=ViewGroup.FOCUS_AFTER_DESCENDANTS
            })
            else -> MoreHolder(ConstraintLayout(c).apply {
                layoutParams=RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,c.pt(84))
            })
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder,position: Int) {
        when(val row=getItem(position)) {
            is PoetryResultRow.Heading -> (holder.itemView as TextView).text=row.label
            is PoetryResultRow.Authors -> (holder as AuthorsHolder).apply {
                cards.setHighlightQuery(row.keyword)
                cards.submitList(row.tiles)
            }
            is PoetryResultRow.Poems -> (holder as PoemsHolder).bind(row)
            is PoetryResultRow.More -> (holder as MoreHolder).apply {
                loading.setLoading(row.loading)
                button.visibility=if(row.loading) View.INVISIBLE else View.VISIBLE
                button.text=if(row.failed) "加载失败，按确定重试" else "继续向下查看更多"
                button.isFocusable=row.failed; button.isClickable=row.failed
            }
        }
    }

    private class SimpleHolder(view: View): RecyclerView.ViewHolder(view)
    private inner class MoreHolder(root: ConstraintLayout): RecyclerView.ViewHolder(root) {
        val button=Button(root.context).apply {
            setBackgroundResource(R.drawable.focus_surface)
            stateListAnimator=null; elevation=0f
            setTextColor(android.graphics.Color.parseColor("#625947"))
            setOnClickListener { retry() }
        }
        val loading=PoetryLoadingIndicator(root.context,compact=true)
        init {
            listOf(button,loading).forEach { child ->
                root.addView(child,ConstraintLayout.LayoutParams(0,0).apply {
                    startToStart=0; endToEnd=0; topToTop=0; bottomToBottom=0
                })
            }
        }
    }
    private inner class AuthorsHolder(grid: PoetryHorizontalGridView): RecyclerView.ViewHolder(grid) {
        val cards=HomeCardAdapter(openAuthor)
        init { grid.adapter=cards }
    }
    private inner class PoemsHolder(root: FrameLayout): RecyclerView.ViewHolder(root) {
        private val slots=List(3) { if(prepared.isNotEmpty()) prepared.removeFirst() else PoetryWorkCard(root.context) }
        init {
            slots.forEachIndexed { index,card ->
                root.addView(card,FrameLayout.LayoutParams(0,root.context.pt(168)))
                card.setOnClickListener {
                    val position=bindingAdapterPosition
                    if(position!=RecyclerView.NO_POSITION) (getItem(position) as? PoetryResultRow.Poems)
                        ?.cards?.getOrNull(index)?.let { openWork(it.id) }
                }
                card.setOnFocusChangeListener { view,hasFocus ->
                    view.updatePoetryFocus()
                    val position=bindingAdapterPosition
                    if(hasFocus && position!=RecyclerView.NO_POSITION)
                        (getItem(position) as? PoetryResultRow.Poems)?.cards?.getOrNull(index)?.let(focused)
                }
            }
        }
        fun bind(row: PoetryResultRow.Poems) {
            slots.forEachIndexed { index,view ->
                val card=row.cards.getOrNull(index)
                view.visibility=if(card==null) View.INVISIBLE else View.VISIBLE
                view.isFocusable=card!=null
                view.isClickable=card!=null
                if(card!=null) view.bind(card,row.keyword)
            }
        }
        fun recycle() { slots.forEach(PoetryWorkCard::resetFocusVisual) }
        fun focusedColumn()=slots.indexOfFirst { it.hasFocus() }
        fun cardView(column: Int)=slots[column]
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        if(holder is PoemsHolder) holder.recycle()
        super.onViewRecycled(holder)
    }

    private class PoemRowLayout(context: android.content.Context): FrameLayout(context) {
        override fun onMeasure(widthMeasureSpec: Int,heightMeasureSpec: Int) {
            val inset=context.pt(24); val gap=context.pt(21)
            val width=((View.MeasureSpec.getSize(widthMeasureSpec)-2*inset-2*gap)/3).coerceAtLeast(0)
            for(i in 0 until childCount) {
                val params=getChildAt(i).layoutParams as LayoutParams
                params.width=width; params.leftMargin=inset+i*(width+gap); params.topMargin=context.pt(9)
            }
            super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        }
    }

    private object Diff: DiffUtil.ItemCallback<PoetryResultRow>() {
        override fun areItemsTheSame(old: PoetryResultRow,next: PoetryResultRow)=old.key==next.key
        override fun areContentsTheSame(old: PoetryResultRow,next: PoetryResultRow)=old==next
    }
}
