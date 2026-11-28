package com.s23debug.menu

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.s23debug.menu.databinding.ItemActionBinding
import com.s23debug.menu.databinding.ItemInfoBinding
import com.s23debug.menu.databinding.ItemSectionBinding
import com.s23debug.menu.databinding.ItemToggleBinding

class MenuAdapter(
    private val onAction: (ActionId) -> Unit,
    private val onToggle: (ToggleId, Boolean) -> Unit,
    private val onInfo: (String, String) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private val rows = mutableListOf<Entry>()

    fun submit(items: List<Entry>) {
        rows.clear()
        rows.addAll(items)
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is Entry.Section -> SECTION
        is Entry.Info -> INFO
        is Entry.Action -> ACTION
        is Entry.Toggle -> TOGGLE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            SECTION -> SectionHolder(ItemSectionBinding.inflate(inflater, parent, false))
            INFO -> InfoHolder(ItemInfoBinding.inflate(inflater, parent, false))
            ACTION -> ActionHolder(ItemActionBinding.inflate(inflater, parent, false))
            else -> ToggleHolder(ItemToggleBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Entry.Section -> (holder as SectionHolder).bind(row)
            is Entry.Info -> (holder as InfoHolder).bind(row)
            is Entry.Action -> (holder as ActionHolder).bind(row)
            is Entry.Toggle -> (holder as ToggleHolder).bind(row)
        }
    }

    private class SectionHolder(private val binding: ItemSectionBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: Entry.Section) {
            binding.title.text = item.title
        }
    }

    private inner class InfoHolder(private val binding: ItemInfoBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: Entry.Info) {
            binding.label.text = item.label
            binding.value.text = item.value
            binding.root.setOnClickListener { onInfo(item.label, item.value) }
        }
    }

    private inner class ActionHolder(private val binding: ItemActionBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: Entry.Action) {
            binding.title.text = item.title
            binding.subtitle.text = item.subtitle
            val color = if (item.tone == Tone.Danger) R.color.danger else R.color.text
            binding.title.setTextColor(ContextCompat.getColor(binding.root.context, color))
            binding.root.setOnClickListener { onAction(item.id) }
        }
    }

    private inner class ToggleHolder(private val binding: ItemToggleBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(item: Entry.Toggle) {
            binding.title.text = item.title
            binding.subtitle.text = item.subtitle
            binding.toggle.setOnCheckedChangeListener(null)
            binding.toggle.isChecked = item.on
            binding.toggle.setOnCheckedChangeListener { _, checked ->
                if (checked != item.on) onToggle(item.id, checked)
            }
            binding.root.setOnClickListener { binding.toggle.toggle() }
        }
    }

    companion object {
        private const val SECTION = 0
        private const val INFO = 1
        private const val ACTION = 2
        private const val TOGGLE = 3
    }
}
