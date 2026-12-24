package com.couchfi.player

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.couchfi.player.library.WpfwArchive
import com.couchfi.player.library.WpfwEpisode
import com.couchfi.player.library.WpfwShow

/** One show's archived episodes, newest first. */
class WpfwEpisodesFragment : Fragment() {

    interface Host {
        fun onPlayWpfwEpisode(show: WpfwShow, episode: WpfwEpisode)
    }

    private val host: Host? get() = activity as? Host

    private lateinit var list: RecyclerView
    private val adapter = BrowseAdapter { item -> onItemClick(item) }
    private var show: WpfwShow? = null
    /** Row to return to after visiting the player. */
    private var lastPosition = 0

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        val v = inflater.inflate(R.layout.fragment_library_browse, container, false)
        v.findViewById<TextView>(R.id.browse_crumb).text = "WPFW"
        val title: TextView = v.findViewById(R.id.browse_title)
        list = v.findViewById(R.id.browse_list)
        list.layoutManager = LinearLayoutManager(requireContext())
        list.adapter = adapter
        load(title)
        return v
    }

    override fun onDestroyView() {
        list.findFocus()?.let { list.findContainingViewHolder(it) }
            ?.let { lastPosition = it.bindingAdapterPosition }
        super.onDestroyView()
    }

    private fun load(title: TextView) {
        val code = arguments?.getString(ARG_CODE).orEmpty()
        Thread {
            val found = try {
                WpfwArchive.shows().firstOrNull { it.code == code }
            } catch (t: Throwable) {
                Log.e(TAG, "archive load failed", t); null
            }
            activity?.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                show = found
                title.text = found?.title ?: "Couldn't load this show"
                adapter.submit(found?.episodes.orEmpty().map { e ->
                    BrowseItem(
                        primary = WpfwArchive.formatAirTime(e.airTimeMs),
                        secondary = describe(e),
                        payload = e,
                    )
                })
                list.scrollToPosition(lastPosition)
                list.post {
                    list.findViewHolderForAdapterPosition(lastPosition)?.itemView?.requestFocus()
                        ?: list.requestFocus()
                }
            }
        }.start()
    }

    private fun describe(e: WpfwEpisode): String {
        val s = e.durationMs / 1000
        val length = "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
        return if (e.daysLeft == null) length else "$length · ${e.daysLeft} days left"
    }

    private fun onItemClick(item: BrowseItem) {
        val episode = item.payload as? WpfwEpisode ?: return
        host?.onPlayWpfwEpisode(show ?: return, episode)
    }

    companion object {
        private const val TAG = "couchfi.wpfw"
        private const val ARG_CODE = "code"

        fun create(code: String) = WpfwEpisodesFragment().apply {
            arguments = Bundle().apply { putString(ARG_CODE, code) }
        }
    }
}
