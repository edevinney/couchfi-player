package com.couchfi.player

import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.couchfi.player.library.WpfwShow

/** The WPFW tab's show list: pinned shows first, then the rest. */
class WpfwShowAdapter(
    private val onOpen: (WpfwShow) -> Unit,
    private val onTogglePin: (WpfwShow) -> Unit,
    private val onRetry: () -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private sealed class Row {
        data class Header(val text: String) : Row()
        data class Show(val show: WpfwShow, val pinned: Boolean) : Row()
        data class Error(val text: String) : Row()
    }

    private var rows: List<Row> = emptyList()

    /** [shows] must already be in alphabetical order. */
    fun submit(shows: List<WpfwShow>, pinnedCodes: Set<String>) {
        val (pinned, others) = shows.partition { it.code in pinnedCodes }
        rows = buildList {
            if (pinned.isNotEmpty()) {
                add(Row.Header("Pinned"))
                pinned.forEach { add(Row.Show(it, true)) }
                add(Row.Header("All other shows"))
            }
            others.forEach { add(Row.Show(it, false)) }
        }
        notifyDataSetChanged()
    }

    fun showError(text: String) {
        rows = listOf(Row.Error(text))
        notifyDataSetChanged()
    }

    fun positionOf(code: String): Int =
        rows.indexOfFirst { it is Row.Show && it.show.code == code }

    fun firstShowPosition(): Int = rows.indexOfFirst { it !is Row.Header }

    /** Used by the A-Z bar, which jumps within the unpinned group. */
    fun primaryAt(position: Int): String? =
        (rows.getOrNull(position) as? Row.Show)?.takeIf { !it.pinned }?.show?.sortKey

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is Row.Header -> TYPE_HEADER
        is Row.Show   -> TYPE_SHOW
        is Row.Error  -> TYPE_ERROR
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val v: View = when (viewType) {
            TYPE_SHOW -> inflater.inflate(R.layout.item_wpfw_show, parent, false)
            TYPE_ERROR -> inflater.inflate(R.layout.item_browse, parent, false)
            else -> TextView(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT,
                )
                setPadding(16, 24, 16, 8)
                textSize = 14f
                setTextColor(0xFF888888.toInt())
            }
        }
        return object : RecyclerView.ViewHolder(v) {}
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val v = holder.itemView
        when (val row = rows[position]) {
            is Row.Header -> (v as TextView).text = row.text
            is Row.Error -> {
                v.findViewById<TextView>(R.id.browse_primary).text = row.text
                v.findViewById<TextView>(R.id.browse_secondary).apply {
                    text = "Select to retry"
                    visibility = View.VISIBLE
                }
                v.setOnClickListener { onRetry() }
            }
            is Row.Show -> {
                val pin = v.findViewById<CheckBox>(R.id.wpfw_pin).apply {
                    isChecked = row.pinned
                    setOnClickListener { onTogglePin(row.show) }
                    // Only reachable with Left from its title, so moving up,
                    // down or in from the tabs always lands on a show name.
                    isFocusable = false
                    setOnFocusChangeListener { view, focused -> if (!focused) view.isFocusable = false }
                }
                v.findViewById<TextView>(R.id.wpfw_title).apply {
                    text = row.show.title
                    setOnClickListener { onOpen(row.show) }
                    setOnKeyListener { _, keyCode, event ->
                        if (keyCode != KeyEvent.KEYCODE_DPAD_LEFT ||
                            event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener false
                        pin.isFocusable = true
                        pin.requestFocus()
                    }
                }
            }
        }
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_SHOW = 1
        const val TYPE_ERROR = 2
    }
}
