package com.wmods.wppenhacer.adapter

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.StrikethroughSpan
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.xposed.core.db.MessageHistoryStore
import com.wmods.wppenhacer.xposed.utils.DesignUtils
import com.wmods.wppenhacer.xposed.utils.TextDiff
import com.wmods.wppenhacer.xposed.utils.Utils

class MessageAdapter(
    context: Context,
    private val items: List<MessageHistoryStore.MessageItem>
) : ArrayAdapter<MessageHistoryStore.MessageItem>(
    context,
    android.R.layout.simple_list_item_2,
    android.R.id.text1,
    items
) {
    override fun getCount(): Int = items.size

    override fun getItem(position: Int): MessageHistoryStore.MessageItem = items[position]

    override fun getItemId(position: Int): Long = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val row = super.getView(position, convertView, parent)
        val message = items[position]
        val messageView = row.findViewById<TextView>(android.R.id.text1)
        messageView.textSize = 14f
        messageView.setTextColor(DesignUtils.getPrimaryTextColor())
        messageView.text = highlightChanges(position)

        val timestampView = row.findViewById<TextView>(android.R.id.text2)
        timestampView.textSize = 12f
        timestampView.alpha = 0.75f
        timestampView.setTypeface(null, Typeface.ITALIC)
        timestampView.setTextColor(DesignUtils.getPrimaryTextColor())
        showPencil(timestampView, message.timestamp != 0L)
        timestampView.text = if (message.timestamp == 0L) {
            context.getString(R.string.message_original)
        } else {
            Utils.getDateTimeFromMillis(message.timestamp)
        }
        return row
    }

    private fun showPencil(view: TextView, visible: Boolean) {
        val icon = if (!visible) null else runCatching {
            context.getDrawable(R.drawable.ic_neo_pencil)?.mutate()?.apply {
                setTint(DesignUtils.getPrimaryTextColor())
                setBounds(0, 0, Utils.dipToPixels(13), Utils.dipToPixels(13))
            }
        }.getOrNull()
        view.compoundDrawablePadding = Utils.dipToPixels(5)
        view.setCompoundDrawablesRelative(icon, null, null, null)
    }

    /** Marks what this version added and removed compared to the one before it. */
    private fun highlightChanges(position: Int): CharSequence {
        val text = items[position].message
        val previous = items.getOrNull(position - 1)?.message ?: return text
        val result = SpannableStringBuilder()
        for (chunk in TextDiff.compute(previous, text)) {
            val start = result.length
            result.append(chunk.text)
            val spans = when (chunk.type) {
                TextDiff.Type.UNCHANGED -> continue
                TextDiff.Type.ADDED -> listOf(BackgroundColorSpan(ADDED_COLOR))
                TextDiff.Type.REMOVED ->
                    listOf(BackgroundColorSpan(REMOVED_COLOR), StrikethroughSpan())
            }
            spans.forEach {
                result.setSpan(it, start, result.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return result
    }

    private companion object {
        // Translucent, so the text stays readable in both themes
        const val ADDED_COLOR = 0x5534A853
        const val REMOVED_COLOR = 0x55EA4335
    }
}
