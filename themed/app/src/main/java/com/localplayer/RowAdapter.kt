package com.localplayer

import android.graphics.drawable.Drawable
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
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
    /** With [addTo], it picks songs for that playlist. With [within], it only looks in that one. */
    data class Search(
        val query: String, val tab: Tab = Tab.SONGS, val addTo: String? = null, val within: String? = null
    ) : Page {
        val hasTabs get() = addTo == null && within == null
    }
}

sealed interface Row {
    /** [queueIndex] is only set in the player's Up next list. */
    class OfSong(val song: Song, val queueIndex: Int = -1) : Row
    class OfGroup(
        val title: String, val subtitle: String, val cover: Uri?, val opens: Page.Detail, val fromSpotify: Boolean = false, val hasMenu: Boolean = true
    ) : Row
}

class RowAdapter(
    private val covers: Covers,
    private val photos: ArtistPhotos,
    private val coverSize: Int,
    private val design: Design,
    private val onMenu: (View, Row) -> Unit,
    private val onOpen: (Row.OfGroup) -> Unit = {}
) : BaseAdapter() {
    var rows = emptyList<Row>()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    var playingId: String? = null

    /** More than one shows groups as tiles. Songs only come one to a row. */
    var columns = 1

    /** Shows track numbers in place of covers. */
    var numbered = false

    /** While picking songs: those picked so far. */
    var picked: Set<String>? = null

    /** Whether the current song is sounding, rather than paused. */
    private var moving = false

    fun setMoving(list: ViewGroup, value: Boolean) {
        moving = value
        for (i in 0 until list.childCount) showMoving(list.getChildAt(i))
    }

    private fun showMoving(row: View) {
        (row.findViewById<View>(R.id.playing_mark) as? PlayingBars)?.moving = moving
    }

    override fun getCount() = (rows.size + columns - 1) / columns
    override fun getViewTypeCount() = 3
    override fun getItemViewType(position: Int) = if (columns > 1) 1 else if (numbered) 2 else 0
    override fun areAllItemsEnabled() = columns == 1
    override fun isEnabled(position: Int) = columns == 1 // Each tile takes its own taps.
    override fun getItem(position: Int) = rows[position]
    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
        if (columns > 1) tiles(convertView as LinearLayout?, position, parent)
        else (convertView ?: newView(parent)).also { bind(it, rows[position]) }

    private fun tiles(old: LinearLayout?, position: Int, parent: ViewGroup): View {
        val line = old?.takeIf { it.childCount == columns } ?: LinearLayout(parent.context).apply {
            val edge = (6 * resources.displayMetrics.density).toInt()
            setPadding(edge, 0, edge, 0)
            repeat(columns) { LayoutInflater.from(context).inflate(R.layout.tile, this) }
        }
        for (i in 0 until columns) {
            val tile = line.getChildAt(i)
            val row = rows.getOrNull(position * columns + i) as Row.OfGroup?
            tile.visibility = if (row == null) View.INVISIBLE else View.VISIBLE
            if (row != null) bindTile(tile, row)
        }
        return line
    }

    private fun bindTile(tile: View, row: Row.OfGroup) {
        val isPlaylist = row.opens.tab == Tab.PLAYLISTS
        val isSquare = row.opens.tab != Tab.GENRES
        tile.findViewById<TextView>(R.id.title).text = row.title
        val subtitle = tile.findViewById<TextView>(R.id.artist)
        subtitle.text = row.subtitle
        subtitle.visibility = if (isSquare) View.VISIBLE else View.GONE
        tile.findViewById<TileCover>(R.id.cover).wide = !isSquare
        // Drawn covers come in just this size, others in the next one up.
        val size = ((if (isPlaylist) 170 else 130) * tile.resources.displayMetrics.density).toInt()
        design.bindTile(tile, covers, row.cover, size)
        showArtist(tile, row, size)
        showSpotify(tile, row)
        tile.setOnClickListener { onOpen(row) }
        bindMenu(tile, row, row.title)
    }

    fun newView(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(if (numbered) R.layout.album_row else R.layout.row, parent, false).also {
            // Old ImageButtons ignore focusable="false" in XML and then block taps on the row.
            it.findViewById<View>(R.id.more).isFocusable = false
        }

    fun bind(view: View, row: Row) {
        val context = view.context
        val title: String
        val subtitle: String
        val cover: Uri?
        when (row) {
            is Row.OfSong -> {
                title = row.song.title
                val artist = row.song.artist ?: context.getString(R.string.unknown_artist)
                subtitle = "$artist • ${formatDuration(row.song.durationMs)}"
                cover = row.song.artUri
            }
            is Row.OfGroup -> {
                title = row.title
                subtitle = row.subtitle
                cover = row.cover
            }
        }
        view.findViewById<TextView>(R.id.title).text = title
        view.findViewById<TextView>(R.id.artist).text = subtitle
        val playing = row is Row.OfSong && row.song.id == playingId
        if (numbered) showTrack(view, (row as Row.OfSong).song, playing)
        else {
            design.bindRow(view, covers, cover, coverSize, playing)
            showArtist(view, row, coverSize)
            showSpotify(view, row)
        }
        showMoving(view)
        bindMenu(view, row, title)
    }

    private fun showArtist(view: View, row: Row, size: Int) {
        val cover = view.findViewById<ImageView>(R.id.cover)
        val artist = (row as? Row.OfGroup)?.takeIf { it.opens.tab == Tab.ARTISTS }?.title
        photos.into(cover, artist.takeIf { cover.visibility == View.VISIBLE }, size) // Some themes have no covers here.
    }

    /** A small white Spotify mark, with a soft shadow, in the corner of synced playlists' covers. */
    private fun showSpotify(view: View, row: Row) {
        val cover = view.findViewById<ImageView>(R.id.cover)
        (cover.getTag(R.id.cover) as? Drawable)?.let { cover.overlay.remove(it) }
        cover.setTag(R.id.cover, null)
        if ((row as? Row.OfGroup)?.fromSpotify != true || cover.visibility != View.VISIBLE) return
        val mark = cover.context.getDrawable(R.drawable.spotify_mark)!!
        cover.setTag(R.id.cover, mark)
        cover.overlay.add(mark)
        placeMark(cover)
        cover.addOnLayoutChangeListener(placer)
    }

    private val placer = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> placeMark(v) }

    private fun placeMark(cover: View) {
        val mark = cover.getTag(R.id.cover) as? Drawable ?: return
        val side = minOf(cover.width, cover.height)
        val logo = side * 0.11f
        val edge = side * 0.04f
        val scale = logo / 112 // The picture is 160px: a 112px logo with 24px around it for the shadow.
        val left = cover.width - edge - logo - 24 * scale
        val top = cover.height - edge - logo - 24 * scale
        mark.setBounds(left.toInt(), top.toInt(), (left + 160 * scale).toInt(), (top + 160 * scale).toInt())
    }

    private fun showTrack(view: View, song: Song, playing: Boolean) {
        val track = view.findViewById<TextView>(R.id.track)
        track.text = (song.track % 1000).takeIf { it > 0 }?.toString() ?: "–" // Thousands count the discs.
        track.visibility = if (playing) View.INVISIBLE else View.VISIBLE
        view.findViewById<View>(R.id.playing_mark).visibility = if (playing) View.VISIBLE else View.GONE
        design.bindTrack(view, covers, song.artUri, playing)
    }

    private fun bindMenu(view: View, row: Row, title: String) {
        val more = view.findViewById<ImageView>(R.id.more)
        val isPicked = picked?.contains((row as? Row.OfSong)?.song?.id)
        val hasMenu = row is Row.OfSong ||
            row is Row.OfGroup && row.hasMenu && row.opens.tab in listOf(Tab.PLAYLISTS, Tab.ALBUMS)
        more.visibility = if (hasMenu) View.VISIBLE else View.GONE
        more.setImageResource(when (isPicked) { null -> R.drawable.ic_more; true -> R.drawable.ic_added; false -> R.drawable.ic_add })
        more.contentDescription = view.context.getString(
            when (isPicked) { null -> R.string.options_for; true -> R.string.remove_song; false -> R.string.add_song }, title
        )
        more.setOnClickListener { onMenu(it, row) }
    }
}
