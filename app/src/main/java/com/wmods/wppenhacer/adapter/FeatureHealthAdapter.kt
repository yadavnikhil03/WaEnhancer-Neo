package com.wmods.wppenhacer.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.databinding.ItemHealthHeadingBinding
import com.wmods.wppenhacer.databinding.ItemHomeStatusBinding
import com.wmods.wppenhacer.xposed.core.FeatureHealth

class FeatureHealthAdapter(
    private val rows: List<Row>,
    private val onFailureClick: (FeatureHealth.Failure) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    sealed interface Row {
        class Heading(val title: String, val note: String) : Row
        class Feature(val title: String, val state: String, val failure: FeatureHealth.Failure?) : Row
    }

    private class HeadingHolder(val binding: ItemHealthHeadingBinding) :
        RecyclerView.ViewHolder(binding.root)

    private class FeatureHolder(val binding: ItemHomeStatusBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun getItemCount() = rows.size

    override fun getItemViewType(position: Int) = if (rows[position] is Row.Heading) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == 0) {
            HeadingHolder(ItemHealthHeadingBinding.inflate(inflater, parent, false))
        } else {
            FeatureHolder(ItemHomeStatusBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is Row.Heading -> with((holder as HeadingHolder).binding) {
                title.text = row.title
                note.text = row.note
            }

            is Row.Feature -> with((holder as FeatureHolder).binding) {
                val color = if (row.failure == null) R.color.log_success else R.color.log_error
                dot.show(root.context.getColor(color), pulse = false)
                title.text = row.title
                summary.text = row.state
                root.setOnClickListener(row.failure?.let { failure -> { onFailureClick(failure) } })
                root.isClickable = row.failure != null
            }
        }
    }
}
