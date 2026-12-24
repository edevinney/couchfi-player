package com.couchfi.player

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.couchfi.player.library.WpfwArchive
import com.couchfi.player.library.WpfwPlaylist
import com.couchfi.player.library.WpfwTrack

/** Track list for the show on air, or for an archived episode. */
class WpfwTracksDialogFragment : DialogFragment() {

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?,
    ): View {
        val v = inflater.inflate(R.layout.fragment_library_browse, container, false)
        val crumb: TextView = v.findViewById(R.id.browse_crumb)
        val title: TextView = v.findViewById(R.id.browse_title)
        val list: RecyclerView = v.findViewById(R.id.browse_list)
        val adapter = BrowseAdapter { }
        list.layoutManager = LinearLayoutManager(requireContext())
        list.adapter = adapter
        crumb.text = "Tracks"
        title.text = arguments?.getString(ARG_SHOW) ?: "On air now"
        load(title, list, adapter)
        return v
    }

    private fun load(title: TextView, list: RecyclerView, adapter: BrowseAdapter) {
        val showName = arguments?.getString(ARG_SHOW)   // null → live
        val airTimeMs = arguments?.getLong(ARG_AIR) ?: 0L
        val durationMs = arguments?.getLong(ARG_DURATION) ?: 0L
        adapter.submit(listOf(BrowseItem("Loading…", null, null)))
        Thread {
            var heading = showName ?: "On air now"
            var message = "No tracks logged"
            val tracks: List<WpfwTrack> = try {
                if (showName == null) {
                    val name = WpfwPlaylist.onAir()?.showName.orEmpty()
                    if (name.isNotEmpty()) heading = name
                    WpfwPlaylist.tracksForShow(WpfwPlaylist.day(System.currentTimeMillis()), name)
                } else {
                    // An episode can run past midnight into the next day's list.
                    val blocks = listOf(airTimeMs, airTimeMs + durationMs)
                        .distinctBy { WpfwArchive.formatAirTime(it, "yyyyMMdd") }
                        .flatMap { WpfwPlaylist.day(it) }
                    WpfwPlaylist.tracksForEpisode(blocks, showName, airTimeMs, durationMs)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "track list failed: ${t.javaClass.simpleName}")
                message = "Couldn't load the track list"
                emptyList()
            }
            activity?.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                title.text = heading
                adapter.submit(
                    if (tracks.isEmpty()) listOf(BrowseItem(message, null, null))
                    else tracks.map { t ->
                        BrowseItem(
                            primary = listOf(t.song, t.artist).filter { it.isNotEmpty() }.joinToString(" — "),
                            secondary = listOf(WpfwArchive.formatAirTime(t.timeMs, "h:mm a"), t.album, t.label)
                                .filter { it.isNotEmpty() }.joinToString(" · "),
                            payload = null,
                        )
                    }
                )
                list.post { list.requestFocus() }
            }
        }.start()
    }

    override fun onStart() {
        super.onStart()
        val metrics = resources.displayMetrics
        dialog?.window?.setLayout(
            (metrics.widthPixels * 0.8f).toInt(), (metrics.heightPixels * 0.9f).toInt(),
        )
    }

    companion object {
        private const val TAG = "couchfi.wpfw"
        private const val ARG_SHOW = "show"
        private const val ARG_AIR = "air"
        private const val ARG_DURATION = "duration"

        fun live() = WpfwTracksDialogFragment()

        fun episode(showName: String, airTimeMs: Long, durationMs: Long) =
            WpfwTracksDialogFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_SHOW, showName)
                    putLong(ARG_AIR, airTimeMs)
                    putLong(ARG_DURATION, durationMs)
                }
            }
    }
}
