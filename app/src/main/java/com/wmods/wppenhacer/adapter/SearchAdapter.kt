package com.wmods.wppenhacer.adapter

import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.google.android.material.color.MaterialColors
import androidx.recyclerview.widget.RecyclerView
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.model.SearchableFeature

/** Adapter for search results grouped under category headers. */
class SearchAdapter(private val listener: OnFeatureClickListener?) :
    RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val items = mutableListOf<Any>()
    private var searchQuery = ""

    fun setFeatures(newFeatures: List<SearchableFeature>) {
        items.clear()
        val groupedFeatures =
            LinkedHashMap<SearchableFeature.Category, MutableList<SearchableFeature>>()
        newFeatures.forEach { feature ->
            groupedFeatures.getOrPut(feature.category) { mutableListOf() }.add(feature)
        }
        groupedFeatures.forEach { (category, features) ->
            items.add(category.titleRes)
            items.addAll(features)
        }
        notifyDataSetChanged()
    }

    fun setSearchQuery(query: String?) {
        searchQuery = query ?: ""
    }

    override fun getItemViewType(position: Int): Int =
        if (items[position] is Int) VIEW_TYPE_HEADER else VIEW_TYPE_ITEM

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val layout = if (viewType == VIEW_TYPE_HEADER) {
            R.layout.item_search_section_header
        } else {
            R.layout.item_search_result
        }
        val view = LayoutInflater.from(parent.context).inflate(layout, parent, false)
        return if (viewType == VIEW_TYPE_HEADER) SectionHeaderViewHolder(view) else SearchResultViewHolder(
            view
        )
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is SectionHeaderViewHolder -> holder.bind(items[position] as Int)
            is SearchResultViewHolder -> holder.bind(
                items[position] as SearchableFeature,
                searchQuery,
                listener
            )
        }
    }

    override fun getItemCount(): Int = items.size

    fun interface OnFeatureClickListener {
        fun onFeatureClick(feature: SearchableFeature)
    }

    private class SectionHeaderViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val sectionTitle: TextView = itemView.findViewById(R.id.sectionTitle)

        fun bind(title: Int) {
            sectionTitle.setText(title)
        }
    }

    private class SearchResultViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val titleTextView: TextView = itemView.findViewById(R.id.featureTitle)
        private val summaryTextView: TextView = itemView.findViewById(R.id.featureSummary)

        fun bind(feature: SearchableFeature, query: String, listener: OnFeatureClickListener?) {
            titleTextView.text = highlightText(feature.title, query)
            val summary = feature.summary
            if (!summary.isNullOrEmpty()) {
                summaryTextView.text = highlightText(summary, query)
                summaryTextView.visibility = View.VISIBLE
            } else {
                summaryTextView.visibility = View.GONE
            }

            itemView.setOnClickListener { listener?.onFeatureClick(feature) }
        }

        private fun highlightText(text: String?, query: String?): CharSequence? {
            if (text == null || query.isNullOrBlank()) return text

            val spannable = SpannableString(text)
            val color = MaterialColors.getColor(itemView, R.attr.colorPrimaryContainer)
            query.trim().split(Regex("\\s+")).forEach { word ->
                val start = text.indexOf(word, ignoreCase = true)
                if (start >= 0) {
                    spannable.setSpan(
                        BackgroundColorSpan(color),
                        start,
                        start + word.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
            return spannable
        }
    }

    private companion object {
        const val VIEW_TYPE_HEADER = 0
        const val VIEW_TYPE_ITEM = 1
    }
}
