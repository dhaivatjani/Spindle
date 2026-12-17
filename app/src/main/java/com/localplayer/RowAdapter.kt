package com.localplayer

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView

enum class Tab(val label: Int) {
    PLAYLISTS(R.string.playlists),
    ARTISTS(R.string.artists),
    ALBUMS(R.string.albums),
    SONGS(R.string.songs),
    GENRES(R.string.genres)
}

/** A screen opened from the tabs. */
sealed interface Page {
    /** One playlist, artist, album or genre. */
    data class Detail(val tab: Tab, val key: String) : Page
    data class Search(val query: String) : Page
}

sealed interface Row {
    /** [queueIndex] is only set in the player's Up next list. */
    class OfSong(val song: Song, val queueIndex: Int = -1) : Row
    class OfGroup(val title: String, val subtitle: String, val cover: Song?, val opens: Page.Detail) : Row
}

class RowAdapter(
    private val covers: Covers,
    private val coverSize: Int,
    private val onMenu: (View, Row) -> Unit
) : BaseAdapter() {
    var rows = emptyList<Row>()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    var playingId: String? = null

    override fun getCount() = rows.size
    override fun getItem(position: Int) = rows[position]
    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
        (convertView ?: newView(parent)).also { bind(it, rows[position]) }

    fun newView(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.row, parent, false).also {
            it.findViewById<View>(R.id.cover).clipToOutline = true
            // Old ImageButtons ignore focusable="false" in XML and then block taps on the row.
            it.findViewById<View>(R.id.more).isFocusable = false
        }

    fun bind(view: View, row: Row) {
        val context = view.context
        val title: String
        val subtitle: String
        val cover: Song?
        when (row) {
            is Row.OfSong -> {
                title = row.song.title
                val artist = row.song.artist ?: context.getString(R.string.unknown_artist)
                subtitle = "$artist • ${formatDuration(row.song.durationMs)}"
                cover = row.song
            }
            is Row.OfGroup -> {
                title = row.title
                subtitle = row.subtitle
                cover = row.cover
            }
        }
        view.findViewById<TextView>(R.id.title).text = title
        view.findViewById<TextView>(R.id.artist).text = subtitle
        covers.into(view.findViewById<ImageView>(R.id.cover), cover?.artUri, coverSize)
        val playing = row is Row.OfSong && row.song.id == playingId
        view.findViewById<View>(R.id.playing_mark).visibility = if (playing) View.VISIBLE else View.GONE
        val more = view.findViewById<View>(R.id.more)
        val hasMenu = row is Row.OfSong ||
            row is Row.OfGroup && row.opens.tab == Tab.PLAYLISTS && row.opens.key != Playlists.FAVOURITES
        more.visibility = if (hasMenu) View.VISIBLE else View.GONE
        more.contentDescription = context.getString(R.string.options_for, title)
        more.setOnClickListener { onMenu(it, row) }
    }
}
