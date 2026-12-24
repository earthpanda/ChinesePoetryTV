package com.chinesepoetry.tv.ui

import android.os.Bundle
import android.os.Parcelable
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import androidx.leanback.widget.ViewHolderTask
import androidx.recyclerview.widget.RecyclerView
import com.chinesepoetry.tv.R
import com.chinesepoetry.tv.databinding.ViewHomeCalendarBinding
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class HomeSection(val id: Int, val title: String, val subtitle: String,
                               val height: Int, val tiles: List<HomeTile>)

/** Each vertical item owns one complete content row and its horizontal position. */
class HomeRowsAdapter(
    private val openTile: (HomeTile) -> Unit,
    private val openWork: (String) -> Unit,
    private val retry: () -> Unit,
    restoredRows: Bundle?,
    private val learningRowHeight: Int,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private var state = HomeState()
    private var sections = emptyList<HomeSection>()
    private val rowStates = Bundle(restoredRows ?: Bundle())
    private val attachedRows = mutableMapOf<Int, SectionHolder>()
    private val preparedRows=mutableMapOf<Int,SectionHolder>()
    private var host: PoetryVerticalGridView?=null
    private var lastInput=0L

    fun noteNavigation() {
        lastInput=android.os.SystemClock.uptimeMillis()
        requestPrewarm()
    }
    private val prepare=object : Runnable {
        override fun run() {
            val grid=host ?: return
            if(!grid.isAttachedToWindow || !grid.isShown || grid.windowVisibility!=View.VISIBLE || sections.isEmpty()) return
            if(grid.scrollState!=RecyclerView.SCROLL_STATE_IDLE || grid.isComputingLayout ||
                android.os.SystemClock.uptimeMillis()-maxOf(lastInput,grid.lastNavigationUptime)<180L) {
                grid.postDelayed(this,100)
                return
            }
            for(section in sections) {
                if(grid.findViewHolderForItemId(section.id.toLong())!=null) continue
                if(section.id in attachedRows && section.id !in preparedRows) continue
                var row=preparedRows[section.id]
                if(row==null) {
                    row=SectionHolder(grid)
                    row.bind(section)
                    preparedRows[section.id]=row
                    grid.postDelayed(this,32)
                    return
                }
                if(row.prepareCard(section)) {
                    grid.postDelayed(this,32)
                    return
                }
            }
        }
    }
    private val scrolling=object : RecyclerView.OnScrollListener() {
        override fun onScrollStateChanged(recyclerView: RecyclerView,newState: Int) {
            host?.removeCallbacks(prepare)
            if(newState==RecyclerView.SCROLL_STATE_IDLE) requestPrewarm()
        }
    }

    fun requestPrewarm() {
        host?.let { it.removeCallbacks(prepare); it.postDelayed(prepare,180) }
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        host=recyclerView as? PoetryVerticalGridView
        recyclerView.addOnScrollListener(scrolling)
        requestPrewarm()
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        recyclerView.removeCallbacks(prepare)
        recyclerView.removeOnScrollListener(scrolling)
        preparedRows.clear()
        host=null
        super.onDetachedFromRecyclerView(recyclerView)
    }

    init {
        setHasStableIds(true)
        stateRestorationPolicy = StateRestorationPolicy.PREVENT
    }

    override fun getItemCount() = sections.size + 1
    override fun getItemId(position: Int) = if (position == 0) 0L else sections[position-1].id.toLong()
    override fun getItemViewType(position: Int) = if (position == 0) 0 else sections[position-1].id

    fun update(value: HomeState) {
        if(state==value && (value.loading || sections.isNotEmpty())) return
        state = value
        notifyItemChanged(0, "calendar")
        if (value.loading || value.failed) return
        val next = sectionModels(value)
        val old = sections
        sections = next
        if (old.isEmpty()) notifyItemRangeInserted(1, next.size)
        else next.forEachIndexed { index, section -> if (section != old[index]) notifyItemChanged(index+1) }
        stateRestorationPolicy = StateRestorationPolicy.ALLOW
        requestPrewarm()
    }

    fun focusCalendar(grid: PoetryVerticalGridView, mayFocus: () -> Boolean) {
        grid.setSelectedPositionSmooth(0, object : ViewHolderTask {
            override fun run(holder: RecyclerView.ViewHolder) {
                if (grid.isShown && mayFocus()) (holder as? CalendarHolder)?.binding?.daily?.requestFocus()
            }
        })
    }

    fun saveRows(): Bundle {
        attachedRows.values.forEach(::remember)
        return Bundle(rowStates)
    }

    private fun remember(holder: SectionHolder) {
        if (holder.sectionId >= 0) rowStates.putParcelable(holder.sectionId.toString(), holder.grid.layoutManager?.onSaveInstanceState())
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
        if (viewType == 0) CalendarHolder(ViewHomeCalendarBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        else preparedRows.remove(viewType) ?: SectionHolder(parent)

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is CalendarHolder) holder.bind()
        else (holder as SectionHolder).bind(sections[position-1])
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        if (holder is SectionHolder) {
            remember(holder)
            if (attachedRows[holder.sectionId] === holder) attachedRows.remove(holder.sectionId)
        }
        super.onViewRecycled(holder)
    }

    private inner class CalendarHolder(val binding: ViewHomeCalendarBinding) : RecyclerView.ViewHolder(binding.root) {
        private var held = false
        private val cards = listOf(binding.daily, binding.tomorrowCard)

        init {
            cards.forEachIndexed { index, card ->
                card.nextFocusUpId = R.id.recommend
                card.nextFocusLeftId = cards[(index-1).coerceAtLeast(0)].id
                card.nextFocusRightId = cards[(index+1).coerceAtMost(cards.lastIndex)].id
                card.setOnKeyListener { _, key, event ->
                    if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        if (event.action == KeyEvent.ACTION_DOWN) {
                            if (event.repeatCount > 0) {
                                held = true
                                cards.forEach { it.animate().cancel(); it.scaleX=1f; it.scaleY=1f }
                            }
                            val next = (index + if (key == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1).coerceIn(cards.indices)
                            cards[next].requestFocus()
                        } else if (event.action == KeyEvent.ACTION_UP && held) {
                            held = false
                            cards.firstOrNull { it.hasFocus() }?.updatePoetryFocus()
                        }
                        true
                    } else { held = false; false }
                }
                card.setOnFocusChangeListener { view, _ ->
                    if (held) { view.animate().cancel(); view.scaleX=1f; view.scaleY=1f }
                    else view.updatePoetryFocus()
                }
            }
            binding.daily.setOnClickListener { state.daily?.let { openWork(it.id) } ?: retry() }
            binding.tomorrowCard.setOnClickListener { state.tomorrow?.let { openWork(it.id) } ?: retry() }
        }

        fun bind() {
            val dateFormat = SimpleDateFormat("M月d日 · EEEE", Locale.SIMPLIFIED_CHINESE)
            binding.dailyDate.text = "今天  ·  " + dateFormat.format(Date())
            binding.tomorrowDate.text = "明天  ·  " + dateFormat.format(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR,1) }.time)
            binding.dailyExcerpt.text = state.excerpt.ifEmpty { if (state.loading) "" else "静候诗来" }
            binding.tomorrowExcerpt.text = state.tomorrowExcerpt.ifEmpty { if (state.loading) "" else "静候诗来" }
            binding.dailyAuthor.text = state.daily?.let { "${it.author} · ${it.title}" }.orEmpty()
            binding.tomorrowAuthor.text = state.tomorrow?.let { "${it.author} · ${it.title}" }.orEmpty()
            binding.homeMessage.isVisible = state.failed
            binding.homeMessage.text = "内容加载失败，按‘发现’重试"
        }
    }

    private inner class SectionHolder(parent: ViewGroup) : RecyclerView.ViewHolder(ConstraintLayout(parent.context)) {
        val grid = PoetryHorizontalGridView(parent.context)
        private val cards=HomeCardAdapter(openTile)
        var sectionId = -1
        private val title = TextView(parent.context)
        private val subtitle = TextView(parent.context)
        private var layoutPrepared=false

        fun prepareCard(section: HomeSection): Boolean {
            if(layoutPrepared) return false
            val c=grid.context
            val width=when(section.id) { 1 -> 150; 2 -> c.learningWidth(); 3 -> 252; else -> 177 }
            val viewport=(host?.width ?: 0)-grid.paddingLeft-grid.paddingRight
            if(viewport<=0) return false
            val count=(viewport+c.pt(width+21)-1)/c.pt(width+21)+1
            if(cards.prepareNext(grid,count,c.pt(section.height+39)-grid.paddingTop-grid.paddingBottom)) return true
            if(!layoutPrepared) {
                val width=host?.width ?: return false
                itemView.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                itemView.layout(0,0,width,itemView.measuredHeight)
                layoutPrepared=true
                return true
            }
            return false
        }

        init {
            val root = itemView as ConstraintLayout
            val c = root.context
            root.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            root.clipChildren = false; root.clipToPadding = false
            val header = ConstraintLayout(c).apply { id=View.generateViewId() }
            root.addView(header, ConstraintLayout.LayoutParams(0,c.resources.getDimensionPixelSize(R.dimen.home_section_header_height)).apply {
                startToStart=0; endToEnd=0; topToTop=0
                topMargin=c.resources.getDimensionPixelSize(R.dimen.home_section_top_margin)
            })
            title.id=View.generateViewId(); title.setTextAppearance(R.style.PoetrySectionTitle)
            title.setSingleLine(true); title.ellipsize=android.text.TextUtils.TruncateAt.END
            header.addView(title,ConstraintLayout.LayoutParams(c.pt(102),ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                startToStart=0; topToTop=0; bottomToBottom=0
            })
            subtitle.textSizePt = 18f; subtitle.setTextColor(android.graphics.Color.parseColor("#A7987F"))
            subtitle.setSingleLine(true); subtitle.ellipsize=android.text.TextUtils.TruncateAt.END
            header.addView(subtitle,ConstraintLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                startToEnd=title.id; endToEnd=0; topToTop=0; bottomToBottom=0
            })
            grid.id=View.generateViewId()
            grid.adapter=cards
            grid.setPadding(c.pt(24),c.pt(24),c.pt(24),c.pt(24))
            grid.isNestedScrollingEnabled=false
            root.addView(grid,ConstraintLayout.LayoutParams(0,0).apply {
                startToStart=0; endToEnd=0; topToBottom=header.id; bottomToBottom=0
            })
        }

        @Suppress("DEPRECATION")
        fun bind(section: HomeSection) {
            if(title.text.toString()!=section.title) title.text=section.title
            if(subtitle.text.toString()!=section.subtitle) subtitle.text=section.subtitle
            val height=grid.context.pt(section.height+39)
            if(grid.layoutParams.height!=height) {
                grid.layoutParams=grid.layoutParams.apply { this.height=height }
            }
            if (sectionId != section.id) {
                remember(this)
                if (attachedRows[sectionId] === this) attachedRows.remove(sectionId)
                sectionId=section.id
                attachedRows[sectionId]=this
                cards.submitList(section.tiles) {
                    if (sectionId == section.id) rowStates.getParcelable<Parcelable>(section.id.toString())?.let {
                        grid.layoutManager?.onRestoreInstanceState(it)
                    }
                }
            } else {
                attachedRows[sectionId]=this
                if(cards.currentList!=section.tiles) cards.submitList(section.tiles)
            }
        }
    }

    private fun sectionModels(value: HomeState): List<HomeSection> {
        val art=mapOf("stage:0" to "primary","stage:1" to "middle","stage:2" to "high","stage:extra" to "classics")
        val names=listOf("李白","杜甫","苏轼","王维","李清照","白居易","辛弃疾","张若虚","柳永","王勃","贺知章","纳兰性德")
        val featured=names.mapNotNull { name -> value.authors.find { it.name==name } }
        val featuredIds=featured.map { it.id }.toSet()
        val authors=featured+value.authors.filterNot { it.id in featuredIds }
        return listOf(
            HomeSection(1,"飞花","拈一字，拾一句",198,value.flying.map { HomeTile(it.id,it.name,"${it.count} 关","flying") }),
            HomeSection(2,"学习","循序读诗，字句成章",learningRowHeight,
                listOf(HomeTile("chain","诗词接龙","20 题 · 诗句填空","chain","chain")) +
                    value.learning.map { HomeTile(it.id,it.name,"${it.count} 篇","stage",art[it.id]) }),
            HomeSection(3,"主题","把心事，读成诗",192,value.themes.mapIndexed { i,it -> HomeTile(it.id,it.name,"${it.count} 篇","theme",tone=i) }),
            HomeSection(4,"作者","隔千年，与故人相逢",285,authors.mapIndexed { i,it -> HomeTile(it.id,it.name,"收录 ${it.count} 篇","poet",tone=i) }),
        )
    }
}
