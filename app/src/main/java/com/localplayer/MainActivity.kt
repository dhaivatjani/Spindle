package com.localplayer

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.LegacyPlayerControlView
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executor
import kotlin.concurrent.thread
import kotlin.math.abs

/** Sent by the notification: opens the app on the full player. */
const val ACTION_SHOW_PLAYER = "com.localplayer.SHOW_PLAYER"

@OptIn(UnstableApi::class)
class MainActivity : Activity() {
    private val permission =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private val libraryView by lazy { findViewById<View>(R.id.library) }
    private val pageTitle by lazy { findViewById<TextView>(R.id.page_title) }
    private val searchField by lazy { findViewById<EditText>(R.id.search_field) }
    private val tabs by lazy { findViewById<ViewGroup>(R.id.tabs) }
    private val list by lazy { findViewById<ListView>(R.id.songs) }
    private val header by lazy { layoutInflater.inflate(R.layout.header, list, false) }
    private val message by lazy { findViewById<TextView>(R.id.message) }
    private val mini by lazy { findViewById<LegacyPlayerControlView>(R.id.mini) }
    private val miniCover by lazy { findViewById<ImageView>(R.id.mini_cover) }
    private val sheet by lazy { findViewById<View>(R.id.sheet) }
    private val largeCover by lazy { findViewById<ImageView>(R.id.cover_large) }
    private val backdrop by lazy { findViewById<ImageView>(R.id.backdrop) }
    private val queueButton by lazy { findViewById<ImageButton>(R.id.queue) }
    private val queueList by lazy { findViewById<RecyclerView>(R.id.queue_list) }
    private val heart by lazy { findViewById<ImageButton>(R.id.favourite) }
    private val controls by lazy { findViewById<LegacyPlayerControlView>(R.id.controls) }
    private val covers by lazy { Covers(contentResolver) }
    private val thumbnail by lazy { (50 * resources.displayMetrics.density).toInt() }
    private val adapter by lazy { RowAdapter(covers, thumbnail, ::showRowMenu) }
    private val queueAdapter by lazy {
        QueueAdapter(RowAdapter(covers, thumbnail, ::showRowMenu), ::playQueued) { from, to ->
            controller?.moveMediaItem(from, to)
        }
    }
    private lateinit var coverSwiper: SongSwiper
    private lateinit var miniSwiper: SongSwiper
    private val coverPeek by lazy { findViewById<ImageView>(R.id.cover_peek) }
    private val miniTitle by lazy { findViewById<TextView>(R.id.mini_title) }
    private val miniPeekCover by lazy { findViewById<ImageView>(R.id.mini_peek_cover) }
    private val miniPeekTitle by lazy { findViewById<TextView>(R.id.mini_peek_title) }
    private val playlists by lazy { Playlists(this) }
    private val settings by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    private lateinit var connection: ListenableFuture<MediaController>
    private var controller: Player? = null
    private var library: Library? = null
    private var tab = Tab.SONGS
    private var page: Page? = null
    private val history = ArrayDeque<Place>()
    private var onScreen = false
    private var playerRequested = false
    private var sheetOpen = false
    private var queueOpen = false
    private var shownCover: Uri? = null
    private var slide = 0
    private var swiped = false
    private var indexBefore = C.INDEX_UNSET

    /** A page and how far down it was, for coming back to it. */
    private class Place(val page: Page?, val row: Int, val offset: Int)

    private val isLandscape get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private var sort: Sort
        get() = Sort.entries[settings.getInt("sort", 0)]
        set(value) = settings.edit().putInt("sort", value.ordinal).apply()

    // region Setup

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main)
        volumeControlStream = AudioManager.STREAM_MUSIC // Otherwise the keys change the ringtone while paused.
        drawBehindSystemBars()
        setUpTopBar()
        setUpList()
        setUpSheet()
        arrangeForOrientation()
        connect()
        if (savedInstanceState == null) readIntent(intent)
        message.setOnClickListener {
            if (!hasPermission()) startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)
                )
            )
        }
        // Before Android 6 the permission is granted at install.
        if (Build.VERSION.SDK_INT >= 23 && savedInstanceState == null && !hasPermission()) {
            requestPermissions(arrayOf(permission), 0)
        }
    }

    @Suppress("DEPRECATION") // The replacements need Android 11.
    private fun drawBehindSystemBars() {
        val root = findViewById<View>(R.id.root)
        root.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        val sheetContent = findViewById<View>(R.id.sheet_content)
        root.setOnApplyWindowInsetsListener { _, insets ->
            for (view in listOf(libraryView, sheetContent)) {
                view.setPadding(
                    insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom
                )
            }
            insets
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        arrangeForOrientation()
        render()
    }

    /** Landscape is short: the tabs take the title's place, and the cover sits beside the controls. */
    private fun arrangeForOrientation() {
        val fill = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val tabScroller = findViewById<View>(R.id.tab_scroller)
        (tabScroller.parent as ViewGroup).removeView(tabScroller)
        if (isLandscape) {
            findViewById<ViewGroup>(R.id.top_bar).addView(tabScroller, 1, LinearLayout.LayoutParams(0, wrap, 1f))
        } else {
            (libraryView as ViewGroup).addView(tabScroller, 1, LinearLayout.LayoutParams(fill, wrap))
        }

        findViewById<LinearLayout>(R.id.sheet_body).orientation =
            if (isLandscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        findViewById<View>(R.id.cover_area).layoutParams =
            if (isLandscape) LinearLayout.LayoutParams(0, fill, 1f) else LinearLayout.LayoutParams(fill, 0, 1f)
        findViewById<View>(R.id.sheet_panel).layoutParams =
            if (isLandscape) LinearLayout.LayoutParams(0, wrap, 1.2f).apply { gravity = Gravity.CENTER_VERTICAL }
            else LinearLayout.LayoutParams(fill, wrap)
    }

    private fun setUpTopBar() {
        for (each in Tab.entries) {
            val view = layoutInflater.inflate(R.layout.tab, tabs, false) as TextView
            view.setText(each.label)
            view.setOnClickListener {
                showTab(each)
            }
            tabs.addView(view)
        }
        findViewById<View>(R.id.back).setOnClickListener { goBack() }
        findViewById<View>(R.id.search).setOnClickListener {
            goTo(Page.Search(""))
            searchField.setText("")
            searchField.requestFocus()
            keyboard().showSoftInput(searchField, 0)
        }
        findViewById<View>(R.id.more_options).setOnClickListener { anchor ->
            showMenu(
                anchor,
                R.string.sort_by to ::chooseSort,
                R.string.sleep_timer to ::chooseSleepTimer,
                R.string.up_next to ::openQueue
            )
        }
        searchField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable) {
                if (page is Page.Search) {
                    page = Page.Search(s.toString())
                    render()
                    scrollTo(0, 0)
                }
            }
        })
        searchField.setOnEditorActionListener { _, _, _ ->
            hideKeyboard()
            true
        }
    }

    private fun setUpList() {
        list.addHeaderView(header, null, false)
        header.findViewById<View>(R.id.header_cover).clipToOutline = true
        val play = header.findViewById<Button>(R.id.play_all)
        val shuffle = header.findViewById<Button>(R.id.shuffle_all)
        for (button in listOf(play, shuffle)) {
            button.compoundDrawablesRelative[0].mutate().setTint(button.currentTextColor)
        }
        play.setOnClickListener {
            controller?.shuffleModeEnabled = false
            playFrom(shownSongs(), 0)
        }
        shuffle.setOnClickListener {
            val songs = shownSongs()
            controller?.shuffleModeEnabled = true
            playFrom(songs, songs.indices.random())
        }
        header.findViewById<View>(R.id.new_playlist).setOnClickListener { askForNewPlaylist { render() } }
        list.adapter = adapter
        list.setOnScrollListener(object : AbsListView.OnScrollListener {
            // An enabled fast scroller swallows taps on the three-dot buttons even while hidden.
            private val stop = Runnable { list.isFastScrollEnabled = false }

            override fun onScrollStateChanged(view: AbsListView, state: Int) {
                list.removeCallbacks(stop)
                if (state == AbsListView.OnScrollListener.SCROLL_STATE_IDLE) list.postDelayed(stop, 1500)
                else list.isFastScrollEnabled = true
            }

            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) = Unit
        })
        list.setOnItemClickListener { _, _, position, _ ->
            val index = position - list.headerViewsCount
            when (val row = adapter.rows[index]) {
                is Row.OfGroup -> goTo(row.opens)
                is Row.OfSong -> {
                    hideKeyboard()
                    playFrom(shownSongs(), index)
                }
            }
        }
    }

    private fun setUpSheet() {
        largeCover.clipToOutline = true
        miniCover.clipToOutline = true
        miniPeekCover.clipToOutline = true
        mini.clipToOutline = true // Songs slide out under the rounded corners.
        mini.setOnClickListener { openSheet() }
        findViewById<View>(R.id.close).setOnClickListener { closeSheet() }
        findViewById<View>(R.id.sleep).setOnClickListener { chooseSleepTimer() }
        queueButton.setOnClickListener { showQueue(!queueOpen) }
        queueList.adapter = queueAdapter
        queueAdapter.dragger.attachToRecyclerView(queueList)
        (queueList.itemAnimator as SimpleItemAnimator).supportsChangeAnimations = false
        val title = findViewById<View>(R.id.sheet_title)
        val artist = findViewById<View>(R.id.sheet_artist)
        title.setOnClickListener { currentSong()?.let(::openAlbum) }
        artist.setOnClickListener { currentSong()?.let(::openArtist) }
        // Long names only scroll while selected.
        for (text in listOf(title, artist, miniTitle)) text.isSelected = true
        heart.setOnClickListener {
            currentId()?.let(::toggleFavourite)
        }
        val swipeDown = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (vy > abs(vx)) closeSheet()
                return true
            }
        })
        sheet.setOnTouchListener { _, event -> swipeDown.onTouchEvent(event) }

        coverPeek.clipToOutline = true
        coverSwiper = SongSwiper(
            findViewById(R.id.cover_frame), largeCover, coverPeek, swipeDown,
            fillPeek = { direction ->
                val song = neighbour(direction)
                if (song != null) replaceCover(coverPeek, song.artworkUri, COVER_SIZE)
                song != null
            },
            onSwiped = { direction ->
                largeCover.setImageDrawable(coverPeek.drawable)
                changeSong(direction)
            }
        )

        val miniFrame = findViewById<View>(R.id.mini_frame)
        miniFrame.setOnClickListener { openSheet() }
        val tapOrSwipeUp = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapUp(e: MotionEvent) = miniFrame.performClick()
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (-vy > abs(vx)) openSheet()
                return true
            }
        })
        miniSwiper = SongSwiper(
            miniFrame, findViewById(R.id.mini_song), findViewById(R.id.mini_peek), tapOrSwipeUp,
            fillPeek = { direction ->
                val song = neighbour(direction)
                if (song != null) {
                    miniPeekTitle.text = song.title
                    replaceCover(miniPeekCover, song.artworkUri, thumbnail)
                }
                song != null
            },
            onSwiped = { direction ->
                miniTitle.text = miniPeekTitle.text
                miniCover.setImageDrawable(miniPeekCover.drawable)
                changeSong(direction)
            }
        )
    }

    private fun changeSong(direction: Int) {
        swiped = true // The swipe already showed the change, so it must not slide again.
        controller?.run { if (direction == NEXT) seekToNextMediaItem() else seekToPreviousMediaItem() }
    }

    /** Loads a cover into a view whose picture may have been swapped since its last load. */
    private fun replaceCover(view: ImageView, uri: Uri?, size: Int) {
        view.tag = null
        covers.into(view, uri, size)
    }

    /** Stays connected while the screen is off, so everything is right the moment it comes back. */
    private fun connect() {
        // Connecting takes a moment. If music is already playing, show it straight from the source.
        PlaybackService.livePlayer?.let(::attach)
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val pending = MediaController.Builder(this, token).buildAsync()
        connection = pending
        pending.addListener({
            if (!pending.isCancelled) {
                attach(pending.get())
                showPlayerIfRequested()
            }
        }, Executor(::runOnUiThread))
    }

    private fun attach(player: Player) {
        controller?.removeListener(playerListener)
        controller = player
        player.addListener(playerListener)
        controls.player = player
        mini.player = player
        showCurrent()
        fillQueue()
    }

    override fun onStart() {
        super.onStart()
        onScreen = true
        refresh()
        if ((controller as? MediaController)?.isConnected == false) { // The service was stopped meanwhile.
            MediaController.releaseFuture(connection)
            connect()
        } else {
            controls.show()
            showCurrent()
            fillQueue()
        }
    }

    override fun onStop() {
        onScreen = false
        // Hidden controls stop their once-a-second updates.
        controls.hide()
        mini.hide()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent) {
        val reopened = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        playerRequested = intent.action == ACTION_SHOW_PLAYER && !reopened
        showPlayerIfRequested()
    }

    private fun showPlayerIfRequested() {
        if (!playerRequested || currentId() == null) return
        playerRequested = false
        openSheet(animate = false)
    }

    override fun onDestroy() {
        controller?.removeListener(playerListener)
        controls.player = null
        mini.player = null
        MediaController.releaseFuture(connection)
        covers.close()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        refresh()
    }

    private fun hasPermission() =
        packageManager.checkPermission(permission, packageName) == PackageManager.PERMISSION_GRANTED

    /** Runs on every return to the app, so newly copied files show up. */
    private fun refresh() {
        if (!hasPermission()) {
            library = null
            return render()
        }
        val known = library?.songs
        thread {
            val songs = loadSongs(contentResolver)
            if (songs == known) return@thread
            show(Library(songs))
            show(Library(songs, loadGenres(contentResolver, songs))) // Slower, so it follows on.
        }
    }

    private fun show(loaded: Library) = runOnUiThread {
        if (!isDestroyed) {
            library = loaded
            render()
            fillQueue()
        }
    }

    // endregion
    // region Pages

    private fun showTab(next: Tab) {
        hideKeyboard()
        history.clear()
        tab = next
        page = null
        render()
        scrollTo(0, 0)
    }

    private fun goTo(next: Page) {
        if (next == page) return
        history.addLast(Place(page, list.firstVisiblePosition, list.getChildAt(0)?.top ?: 0))
        if (next !is Page.Search) hideKeyboard()
        page = next
        render()
        scrollTo(0, 0)
    }

    private fun goBack() {
        val place = history.removeLast()
        hideKeyboard()
        page = place.page
        (place.page as? Page.Search)?.let { searchField.setText(it.query) }
        render()
        scrollTo(place.row, place.offset)
    }

    /** Waits for layout: the list resets its position when the tabs appear or disappear above it. */
    private fun scrollTo(row: Int, offset: Int) {
        list.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                list.viewTreeObserver.removeOnPreDrawListener(this)
                list.setSelectionFromTop(row, offset)
                return false // Skips this frame, so the wrong position never shows.
            }
        })
        list.invalidate()
    }

    private fun openAlbum(song: Song) {
        closeSheet()
        goTo(Page.Detail(Tab.ALBUMS, song.albumId.toString()))
    }

    private fun openArtist(song: Song) {
        fun open(name: String) {
            closeSheet()
            goTo(Page.Detail(Tab.ARTISTS, name.lowercase()))
        }
        if (song.artists.size < 2) return song.artists.forEach(::open)
        AlertDialog.Builder(this)
            .setTitle(R.string.choose_artist)
            .setItems(song.artists.toTypedArray()) { _, which -> open(song.artists[which]) }
            .show()
    }

    @Deprecated("Still called because the manifest opts out of predictive back")
    @SuppressLint("GestureBackNavigation")
    @Suppress("DEPRECATION")
    override fun onBackPressed() = when {
        sheetOpen -> closeSheet()
        history.isNotEmpty() -> goBack()
        else -> super.onBackPressed()
    }

    private fun groups(of: Tab): List<Group> = library?.run {
        when (of) {
            Tab.ARTISTS -> artists
            Tab.ALBUMS -> albums
            Tab.GENRES -> genres
            Tab.PLAYLISTS -> playlists.names.map { name ->
                Group(name, playlistTitle(name), null, playlists[name].mapNotNull(byId::get))
            }
            Tab.SONGS -> emptyList()
        }
    }.orEmpty()

    private fun rowsFor(page: Page?): List<Row> {
        val library = library ?: return emptyList()
        return when (page) {
            null ->
                if (tab == Tab.SONGS) sort.apply(library.songs).map { Row.OfSong(it) }
                else groups(tab).map { group ->
                    val count = resources.getQuantityString(R.plurals.song_count, group.songs.size, group.songs.size)
                    val subtitle =
                        if (tab == Tab.ALBUMS) "${group.artist ?: getString(R.string.various_artists)} • $count"
                        else count
                    Row.OfGroup(group.title, subtitle, group.songs.firstOrNull(), Page.Detail(tab, group.key))
                }
            is Page.Detail -> groups(page.tab).find { it.key == page.key }?.songs.orEmpty().map { Row.OfSong(it) }
            is Page.Search -> library.search(page.query).map { Row.OfSong(it) }
        }
    }

    /** The current song and what follows it, in the order it will really play. */
    private fun upNext(): List<Row.OfSong> {
        val library = library ?: return emptyList()
        val player = controller ?: return emptyList()
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return emptyList()
        val window = Timeline.Window()
        // shortcut: shows the next 200 songs, raise it if anyone scrolls that far.
        return generateSequence(player.currentMediaItemIndex) { index ->
            timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
                .takeIf { it != C.INDEX_UNSET }
        }.take(200).mapNotNull { index ->
            library.byId[timeline.getWindow(index, window).mediaItem.mediaId]?.let { Row.OfSong(it, index) }
        }.toList()
    }

    private fun shownSongs() = adapter.rows.filterIsInstance<Row.OfSong>().map { it.song }

    private fun render() {
        val page = page
        val rows = rowsFor(page)
        adapter.rows = rows

        val searching = page is Page.Search
        pageTitle.text = when (page) {
            null -> getString(R.string.library)
            is Page.Detail -> groups(page.tab).find { it.key == page.key }?.title
            is Page.Search -> null
        }
        pageTitle.show(!searching && !(isLandscape && page == null))
        searchField.show(searching)
        findViewById<View>(R.id.search).show(!searching)
        findViewById<View>(R.id.back).show(page != null)
        findViewById<View>(R.id.tab_scroller).show(page == null)
        Tab.entries.forEachIndexed { i, each -> tabs.getChildAt(i).isSelected = each == tab }

        val songs = rows.size.takeIf { rows.firstOrNull() is Row.OfSong } ?: 0
        val playable = songs > 0 && !searching
        header.findViewById<View>(R.id.play_buttons).show(playable)
        header.findViewById<TextView>(R.id.count).run {
            show(playable)
            text = resources.getQuantityString(R.plurals.song_count, songs, songs)
        }
        header.findViewById<View>(R.id.new_playlist).show(page == null && tab == Tab.PLAYLISTS && library != null)
        header.findViewById<ImageView>(R.id.header_cover).run {
            val album = (rows.firstOrNull() as? Row.OfSong)?.song
                ?.takeIf { page is Page.Detail && page.tab == Tab.ALBUMS }
            show(album != null)
            if (album != null) covers.into(this, album.artUri, 300)
        }

        val problem = when {
            !hasPermission() -> R.string.need_permission
            rows.isNotEmpty() || library == null || searching && (page as Page.Search).query.isBlank() -> 0
            library!!.songs.isEmpty() -> R.string.no_songs
            searching -> R.string.no_matches
            page is Page.Detail -> R.string.empty_playlist
            else -> R.string.nothing_tagged
        }
        message.show(problem != 0)
        if (problem != 0) message.setText(problem)
        showCurrent()
    }

    private fun playlistTitle(name: String) =
        if (name == Playlists.FAVOURITES) getString(R.string.favourites) else name

    // endregion
    // region Menus and dialogs

    private fun showMenu(anchor: View, vararg items: Pair<Int, () -> Unit>?) {
        val popup = PopupMenu(this, anchor)
        for ((label, action) in items.filterNotNull()) {
            popup.menu.add(label).setOnMenuItemClickListener {
                action()
                true
            }
        }
        popup.show()
    }

    private fun showRowMenu(anchor: View, row: Row) = when (row) {
        is Row.OfGroup -> showMenu(
            anchor,
            R.string.rename to { askForRename(row.title) },
            R.string.delete to { confirmDelete(row.title) }
        )
        is Row.OfSong -> showSongMenu(anchor, row.song, row.queueIndex)
    }

    private fun showSongMenu(anchor: View, song: Song, queueIndex: Int) {
        val openPlaylist = (page as? Page.Detail)?.takeIf { it.tab == Tab.PLAYLISTS }?.key
        val isFavourite = song.id in playlists[Playlists.FAVOURITES]
        val queued = if (queueIndex < 0) emptyList() else upNext()
        val place = queued.indexOfFirst { it.queueIndex == queueIndex }
        showMenu(
            anchor,
            if (queueIndex < 0) R.string.play_next to { playNext(song) } else null,
            if (place > 1) R.string.move_up to { moveQueued(place, place - 1) } else null,
            if (place in 1 until queued.lastIndex) R.string.move_down to { moveQueued(place, place + 1) } else null,
            if (queueIndex >= 0 && queueIndex != controller?.currentMediaItemIndex) {
                R.string.remove_from_queue to { controller?.removeMediaItem(queueIndex) ?: Unit }
            } else null,
            (if (isFavourite) R.string.remove_favourite else R.string.add_favourite) to { toggleFavourite(song.id) },
            R.string.add_to_playlist to { choosePlaylist(song) },
            if (openPlaylist != null && openPlaylist != Playlists.FAVOURITES) {
                R.string.remove_from_playlist to {
                    playlists.remove(openPlaylist, song.id)
                    render()
                }
            } else null,
            R.string.go_to_album to { openAlbum(song) },
            if (song.artists.isNotEmpty()) R.string.go_to_artist to { openArtist(song) } else null
        )
    }

    private fun toggleFavourite(id: String) {
        val favourites = Playlists.FAVOURITES
        if (id in playlists[favourites]) playlists.remove(favourites, id) else playlists.add(favourites, id)
        if (tab == Tab.PLAYLISTS || page is Page.Detail) render() else showCurrent()
    }

    private fun choosePlaylist(song: Song) {
        val names = playlists.names - Playlists.FAVOURITES
        AlertDialog.Builder(this)
            .setTitle(R.string.add_to_playlist)
            .setItems((listOf(getString(R.string.new_playlist)) + names).toTypedArray()) { _, which ->
                if (which == 0) askForNewPlaylist { addToPlaylist(it, song) }
                else addToPlaylist(names[which - 1], song)
            }
            .show()
    }

    private fun addToPlaylist(name: String, song: Song) {
        playlists.add(name, song.id)
        toast(getString(R.string.added_to, name))
        render()
    }

    private fun askForNewPlaylist(then: (String) -> Unit) = askForName(R.string.new_playlist, "") {
        playlists.create(it)
        then(it)
    }

    private fun askForRename(old: String) = askForName(R.string.rename, old) {
        playlists.rename(old, it)
        render()
    }

    private fun askForName(title: Int, current: String, then: (String) -> Unit) {
        val field = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setHint(R.string.playlist_name)
            setText(current)
            setSelection(current.length)
        }
        val margin = (20 * resources.displayMetrics.density).toInt()
        val frame = FrameLayout(this).apply {
            setPadding(margin, margin / 2, margin, 0)
            addView(field)
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(frame)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = field.text.toString().trim()
                when {
                    name.isEmpty() || name == current -> Unit
                    name in playlists && !name.equals(current, ignoreCase = true) -> toast(getString(R.string.name_taken))
                    else -> then(name)
                }
            }
            .show()
    }

    private fun confirmDelete(name: String) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.delete_playlist, name))
            .setMessage(R.string.delete_playlist_note)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                playlists.delete(name)
                render()
            }
            .show()
    }

    private fun chooseSort() {
        AlertDialog.Builder(this)
            .setTitle(R.string.sort_by)
            .setSingleChoiceItems(
                Sort.entries.map { getString(it.label) }.toTypedArray(), sort.ordinal
            ) { dialog, which ->
                sort = Sort.entries[which]
                showTab(Tab.SONGS)
                dialog.dismiss()
            }
            .show()
    }

    private fun chooseSleepTimer() {
        val left = PlaybackService.sleepMinutesLeft
        val choices = if (left > 0) listOf(0, 15, 30, 45, 60) else listOf(15, 30, 45, 60)
        AlertDialog.Builder(this)
            .setTitle(
                if (left > 0) resources.getQuantityString(R.plurals.sleeping_in, left, left)
                else getString(R.string.sleep_timer)
            )
            .setItems(choices.map {
                if (it == 0) getString(R.string.turn_off)
                else resources.getQuantityString(R.plurals.minutes, it, it)
            }.toTypedArray()) { _, which -> PlaybackService.sleepAfter(choices[which]) }
            .show()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun keyboard() = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager

    private fun hideKeyboard() {
        keyboard().hideSoftInputFromWindow(searchField.windowToken, 0)
    }

    // endregion
    // region Playback

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (!onScreen) return // onStart catches up.
            slide = when {
                swiped || reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> 0
                controller?.nextMediaItemIndex == indexBefore -> PREVIOUS
                else -> NEXT
            }
            swiped = false
            if (slide != 0 && !sheetOpen && !miniSwiper.isDragging) miniSwiper.slideIn(slide) {
                miniPeekTitle.text = miniTitle.text
                miniPeekCover.setImageDrawable(miniCover.drawable)
                showCurrent()
            } else showCurrent()
            fillQueue()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) fillQueue()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = fillQueue()

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = resizeCover()

        override fun onPlayerError(error: PlaybackException) = toast(getString(R.string.cannot_play))
    }

    private fun currentId() = controller?.currentMediaItem?.mediaId

    private fun currentSong() = library?.byId?.get(currentId())

    private fun openQueue() {
        if (currentId() == null) return toast(getString(R.string.empty_queue))
        showQueue(true)
        openSheet()
    }

    /** Swaps the cover for the list of coming songs, and back. */
    @Suppress("DEPRECATION") // The replacement getColor needs Android 6.
    private fun showQueue(open: Boolean) {
        queueOpen = open
        findViewById<View>(R.id.cover_frame).show(!open)
        queueList.show(open)
        backdrop.setColorFilter(if (open) 0x80000000.toInt() else 0) // Keeps the list readable.
        queueButton.setColorFilter(if (open) resources.getColor(R.color.accent) else Color.WHITE)
        fillQueue()
        queueList.scrollToPosition(0)
    }

    private fun fillQueue() {
        if (!queueOpen || !onScreen) return
        val atTop = !queueList.canScrollVertically(-1)
        queueAdapter.show(upNext())
        if (atTop) queueList.scrollToPosition(0) // Otherwise going back a song would hide it above.
    }

    private fun playQueued(index: Int) {
        controller?.run {
            seekTo(index, 0)
            prepare()
            play()
        }
    }

    private fun moveQueued(from: Int, to: Int) {
        val rows = upNext()
        controller?.moveMediaItem(rows[from].queueIndex, rows[to].queueIndex)
    }

    /** The song a swipe would go to, or null at either end of the queue. */
    private fun neighbour(direction: Int): MediaMetadata? {
        val player = controller ?: return null
        val index = if (direction == NEXT) player.nextMediaItemIndex else player.previousMediaItemIndex
        return if (index == C.INDEX_UNSET) null else player.getMediaItemAt(index).mediaMetadata
    }

    private fun playFrom(songs: List<Song>, index: Int) {
        controller?.run {
            setMediaItems(songs.map { it.mediaItem }, index, 0)
            prepare()
            play()
        }
        showCurrent()
    }

    private fun playNext(song: Song) {
        val player = controller ?: return
        if (player.mediaItemCount == 0) return playFrom(listOf(song), 0)
        player.addMediaItem(player.currentMediaItemIndex + 1, song.mediaItem)
        toast(getString(R.string.playing_next))
    }

    private fun showCurrent() {
        val current = controller?.currentMediaItem
        list.clearChoices()
        val position = adapter.rows.indexOfFirst { it is Row.OfSong && it.song.id == current?.mediaId }
        if (position >= 0) list.setItemChecked(position + list.headerViewsCount, true)
        adapter.playingId = current?.mediaId
        adapter.notifyDataSetChanged()

        if (current == null) return mini.hide()
        mini.show()
        val song = current.mediaMetadata
        miniTitle.text = song.title
        findViewById<TextView>(R.id.sheet_title).text = song.title
        findViewById<TextView>(R.id.sheet_artist).text = song.artist ?: getString(R.string.unknown_artist)
        val isFavourite = current.mediaId in playlists[Playlists.FAVOURITES]
        heart.setImageResource(if (isFavourite) R.drawable.ic_heart else R.drawable.ic_heart_outline)
        heart.contentDescription =
            getString(if (isFavourite) R.string.remove_favourite else R.string.add_favourite)
        resizeCover()
        indexBefore = controller?.currentMediaItemIndex ?: C.INDEX_UNSET
        val uri = song.artworkUri
        covers.into(miniCover, uri, thumbnail)
        if (uri != shownCover) {
            shownCover = uri
            covers.load(uri, COVER_SIZE, { shownCover == uri }) {
                showCover(it)
                // Ready for the next swipe.
                for (near in listOfNotNull(neighbour(NEXT), neighbour(PREVIOUS))) {
                    for (size in listOf(COVER_SIZE, thumbnail)) covers.load(near.artworkUri, size, { true }) {}
                }
            }
        }
    }

    private fun showCover(cover: Bitmap?) {
        val show = {
            if (cover == null) largeCover.setImageResource(R.drawable.ic_no_cover)
            else largeCover.setImageBitmap(cover)
        }
        if (slide != 0 && sheetOpen && !queueOpen && !coverSwiper.isDragging) coverSwiper.slideIn(slide) {
            coverPeek.setImageDrawable(largeCover.drawable)
            show()
        } else show()
        slide = 0
        if (cover == null) return backdrop.setImageDrawable(null)
        // Shrinking and stretching stands in for a real blur, which needs Android 12.
        val tiny = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(cover, 64, 64, true), 6, 6, true)
        backdrop.setImageBitmap(Bitmap.createScaledBitmap(tiny, 48, 48, true))
    }

    /** The cover sits back while paused and comes forward while playing. */
    private fun resizeCover() {
        val scale = if (controller?.playWhenReady == true) 1f else 0.82f
        largeCover.animate().scaleX(scale).scaleY(scale).setDuration(350).setInterpolator(EASE_OUT)
    }

    private fun openSheet(animate: Boolean = true) {
        if (sheetOpen) return
        sheetOpen = true
        hideKeyboard()
        // A restored song has no known length until it is prepared.
        controller?.run { if (playbackState == Player.STATE_IDLE) prepare() }
        sheet.visibility = View.VISIBLE
        if (!animate) {
            sheet.animate().cancel()
            sheet.translationY = 0f
            libraryView.visibility = View.INVISIBLE
            return
        }
        sheet.translationY = libraryView.height.toFloat()
        sheet.animate().translationY(0f).setDuration(350).setInterpolator(EASE_OUT)
            .withEndAction { if (sheetOpen) libraryView.visibility = View.INVISIBLE }
    }

    private fun closeSheet() {
        if (!sheetOpen) return
        sheetOpen = false
        libraryView.visibility = View.VISIBLE
        sheet.animate().translationY(libraryView.height.toFloat()).setDuration(250).setInterpolator(EASE_OUT)
            .withEndAction { if (!sheetOpen) sheet.visibility = View.GONE }
    }

    // endregion

    private companion object {
        val EASE_OUT = DecelerateInterpolator(2.5f)
        const val COVER_SIZE = 400

        fun View.show(visible: Boolean) {
            visibility = if (visible) View.VISIBLE else View.GONE
        }
    }
}
