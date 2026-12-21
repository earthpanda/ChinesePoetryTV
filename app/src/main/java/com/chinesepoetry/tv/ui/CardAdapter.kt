package com.chinesepoetry.tv.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.chinesepoetry.tv.databinding.ItemCardBinding

data class CardRow(val id: String, val title: String, val subtitle: String)

class CardAdapter(private val open: (CardRow) -> Unit, private val focused: (String) -> Unit) :
    ListAdapter<CardRow, CardAdapter.Holder>(DIFF) {
    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }

    inner class Holder(val binding: ItemCardBinding) : RecyclerView.ViewHolder(binding.root) {
        init {
            binding.root.setOnClickListener { currentRow()?.let(open) }
            binding.root.setOnFocusChangeListener { _, hasFocus ->
                if (hasFocus) currentRow()?.let { focused(it.id) }
            }
        }
        private fun currentRow() = bindingAdapterPosition.takeIf { it != RecyclerView.NO_POSITION }?.let { getItem(it) }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemCardBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.binding.title.text = getItem(position).title
        holder.binding.subtitle.text = getItem(position).subtitle
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<CardRow>() {
            override fun areItemsTheSame(oldItem: CardRow, newItem: CardRow) = oldItem.id == newItem.id
            override fun areContentsTheSame(oldItem: CardRow, newItem: CardRow) = oldItem == newItem
        }
    }
}
