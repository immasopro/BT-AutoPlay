package ru.zvuk.btautoplay

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import ru.zvuk.btautoplay.databinding.ItemBtDeviceBinding

class DevicesAdapter(
    private val onToggle: (mac: String, selected: Boolean) -> Unit
) : RecyclerView.Adapter<DevicesAdapter.Holder>() {

    private val items = mutableListOf<BtDeviceItem>()

    fun submit(list: List<BtDeviceItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemBtDeviceBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class Holder(
        private val binding: ItemBtDeviceBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: BtDeviceItem) {
            binding.deviceCheck.setOnCheckedChangeListener(null)
            binding.deviceCheck.text = "${item.name}\n${item.mac}"
            binding.deviceCheck.isChecked = item.selected
            binding.deviceCheck.setOnCheckedChangeListener { _, isChecked ->
                onToggle(item.mac, isChecked)
            }
        }
    }
}
