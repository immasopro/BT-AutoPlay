package ru.btautoplay

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import ru.btautoplay.databinding.ItemTargetAppBinding

class TargetAppsAdapter(
    private val onClick: (TargetAppItem) -> Unit
) : RecyclerView.Adapter<TargetAppsAdapter.VH>() {

    private val items = mutableListOf<TargetAppItem>()

    fun submit(list: List<TargetAppItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemTargetAppBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class VH(
        private val binding: ItemTargetAppBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: TargetAppItem) {
            binding.appLabel.text = item.label
            binding.appPackage.text = item.packageName
            binding.root.isSelected = item.selected
            binding.selectedMark.visibility =
                if (item.selected) android.view.View.VISIBLE else android.view.View.GONE
            binding.root.setOnClickListener { onClick(item) }
        }
    }
}
