package com.localplayer

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Rect
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.ContextThemeWrapper
import android.view.GestureDetector
import android.view.Gravity
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.properties.ReadOnlyProperty
import kotlin.reflect.KProperty

/** Sent by the notification: opens the app on the full player. */
const val ACTION_SHOW_PLAYER = "com.localplayer.SHOW_PLAYER"

class MainActivity : Activity() {
    private val permission =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private val slider by perLook { findViewById<SlidingPlayer>(R.id.root) }
    private val sheetOpen get() = slider.isOpen
    private val libraryView by perLook { findViewById<View>(R.id.library) }
    private val pageTitle by perLook { findViewById<TextView>(R.id.page_title) }
    private val searchField by perLook { findViewById<EditText>(R.id.search_field) }
    private val tabs by perLook { findViewById<ViewGroup>(R.id.tabs) }
    private val tabScroller by perLook { findViewById<HorizontalScrollView>(R.id.tab_scroller) }
    private val tabMarker by perLook { look.design.tabMarker(tabs)?.also { @Suppress("DEPRECATION") tabs.setBackgroundDrawable(it) } }
    private val viewMode by perLook { findViewById<ImageButton>(R.id.view_mode) }
    private val list by perLook { findViewById<ListView>(R.id.songs) }
    private val header by perLook { newHeader() }
    private val swipeFrame by perLook { findViewById<SideSwipeFrame>(R.id.swipe_frame) }
    private val peekList by perLook { findViewById<ListView>(R.id.peek_songs) }
    private val peekHeader by perLook { newHeader() }
    private val peekAdapter by perLook { RowAdapter(covers, photos, thumbnail, look.design, { _, _ -> }) }
    private val queueHint by perLook { findViewById<TextView>(R.id.queue_hint) }
    /** An album page's big cover, title and buttons, in place of [header]. */
    private val hero by perLook { layoutInflater.inflate(R.layout.album_header, list, false) }
    private val heroCover by perLook { findViewById<ImageView>(R.id.hero_cover) }
    private val heroShade by perLook { findViewById<View>(R.id.hero_shade) }
    private val topBar by perLook { findViewById<View>(R.id.top_bar) }
    private val topBarHeight by perLook { topBar.layoutParams.height }
    private var statusBar = 0
    private val message by perLook { findViewById<TextView>(R.id.message) }
    private val mini by perLook { findViewById<Controls>(R.id.mini) }
    private val miniCover by perLook { findViewById<ImageView>(R.id.mini_cover) }
    private val sheet by perLook { findViewById<View>(R.id.sheet) }
    private val largeCover by perLook { findViewById<ImageView>(R.id.cover_large) }
    private val queueButton by perLook { findViewById<ImageButton>(R.id.queue) }
    private val queueList by perLook { findViewById<RecyclerView>(R.id.queue_list) }
    private val lyricsList by perLook { findViewById<LyricsList>(R.id.lyrics_list) }
    private val lyricsFinder by lazy { LyricsFinder(this) }
    private val lyricsTicker = Handler(Looper.getMainLooper())
    private val heart by perLook { findViewById<ImageButton>(R.id.favourite) }
    private val addTo by perLook { findViewById<ImageButton>(R.id.add_to) }
    private val controls by perLook { findViewById<Controls>(R.id.controls) }
    private val covers by lazy { Covers(contentResolver) }
    private val spotify by lazy { Spotify(getSharedPreferences("spotify", MODE_PRIVATE)) }
    private val photos by lazy { ArtistPhotos(this, spotify) }
    private val thumbnail by lazy { (50 * resources.displayMetrics.density).toInt() }
    private val adapter by perLook { RowAdapter(covers, photos, thumbnail, look.design, ::showRowMenu) { goTo(it.opens) } }
    private val queueAdapter by perLook {
        QueueAdapter(RowAdapter(covers, photos, thumbnail, look.design, ::showRowMenu), ::playQueued) { from, to ->
            controller?.moveMediaItem(from, to)
        }
    }
    private lateinit var look: Look
    private var themed: Context? = null
    private lateinit var coverSwiper: SongSwiper
    private lateinit var miniSwiper: SongSwiper
    private val coverPeek by perLook { findViewById<ImageView>(R.id.cover_peek) }
    private val miniTitle by perLook { findViewById<TextView>(R.id.mini_title) }
    private val miniPeekCover by perLook { findViewById<ImageView>(R.id.mini_peek_cover) }
    private val miniPeekTitle by perLook { findViewById<TextView>(R.id.mini_peek_title) }
    private lateinit var playlists: Playlists
    private val settings by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    private var controller: Player? = null
    private var library: Library? = null
    private var tab = Tab.SONGS
    private var page: Page? = null
    private val history = ArrayDeque<Place>()
    private var onScreen = false

    /** The playlist a picture is being chosen for, in another app. */
    private var pictureFor: String? = null
    private var playerRequested = false
    private var panel = Panel.COVER

    /** The song whose words are in [lyricsList], or on their way there. */
    @Volatile
    private var lyricsOf: String? = null
    private var shownCover: Uri? = null
    private var slide = 0
    private var swiped = false
    private var indexBefore = INDEX_UNSET

    /** A page and how far down it was, for coming back to it. */
    private class Place(val page: Page?, val row: Int, val offset: Int)

    private val isLandscape get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private var sort: Sort
        get() = Sort.entries[settings.getInt("sort", 0)]
        set(value) = settings.edit().putInt("sort", value.ordinal).apply()

    // region Setup

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        wear(Look.saved(base))
    }

    private fun wear(next: Look) {
        look = next
        themed = ContextThemeWrapper(next.wrap(baseContext), R.style.AppTheme)
    }

    // Views and dialogs ask the screen for these, so they always get the current theme's.
    override fun getResources(): Resources = themed?.resources ?: super.getResources()
    override fun getTheme(): Resources.Theme = themed?.theme ?: super.getTheme()

    /** Like lazy, but starts over when the theme changes. */
    private fun <T> perLook(make: () -> T) = object : ReadOnlyProperty<Any?, T> {
        private var madeFor: Context? = null
        private var value: T? = null

        @Suppress("UNCHECKED_CAST")
        override fun getValue(thisRef: Any?, property: KProperty<*>): T {
            if (madeFor !== themed) {
                value = make()
                madeFor = themed
            }
            return value as T
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Fonts.install(this)
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC // Otherwise the keys change the ringtone while paused.
        setUpScreen()
        playlists = Playlists(this) // render() below needs them before onStart.
        render() // Old phones take seconds to read the songs; until then this says so.
        photos // Clears out old ones.
        PhotoWork.schedule(this)
        connect()
        if (savedInstanceState == null) readIntent(intent)
        pictureFor = savedInstanceState?.getString("pictureFor")
        // Before Android 6 the permission is granted at install.
        if (Build.VERSION.SDK_INT >= 23 && savedInstanceState == null && !hasPermission()) {
            requestPermissions(arrayOf(permission), 0)
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("pictureFor", pictureFor)
    }

    /** Whether the keyboard is up. On a short screen the mini player would then hide the results. */
    private var typing = false

    private fun watchKeyboard() {
        val root = findViewById<View>(R.id.root)
        root.viewTreeObserver.addOnGlobalLayoutListener {
            val up = root.rootView.height - root.height > 150 * resources.displayMetrics.density
            if (up != typing) {
                typing = up
                showCurrent()
            }
        }
    }

    private fun setUpScreen() {
        setContentView(R.layout.main)
        watchKeyboard()
        drawBehindSystemBars()
        setUpTopBar()
        setUpList()
        setUpSheet()
        arrangeForOrientation()
        message.setOnClickListener {
            if (!hasPermission()) startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)
                )
            )
        }
    }

    @Suppress("DEPRECATION") // The replacements need Android 11.
    private fun drawBehindSystemBars() {
        val root = findViewById<View>(R.id.root)
        root.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        val sheetContent = findViewById<View>(R.id.sheet_content)
        if (Build.VERSION.SDK_INT < 20) return // Older phones keep the app below the bars.
        root.setOnApplyWindowInsetsListener { _, insets ->
            for (view in listOf(libraryView, sheetContent)) {
                view.setPadding(
                    insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom
                )
            }
            statusBar = insets.systemWindowInsetTop
            arrangeHero()
            insets
        }
        root.requestApplyInsets() // The window only sends them by itself the first time.
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (Build.VERSION.SDK_INT < 17) look.wrap(baseContext) // Android just put the phone's own back.
        arrangeForOrientation()
        renderInPlace()
    }

    /** As the layout file has them, with the design's margins. */
    private val portraitTabs by perLook { findViewById<View>(R.id.tab_scroller).layoutParams }

    /** Landscape is short: the tabs take the title's place, and the cover sits beside the controls. */
    private fun arrangeForOrientation() {
        val fill = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val portraitTabs = portraitTabs // Read before the tabs move for the first time.
        (tabScroller.parent as ViewGroup).removeView(tabScroller)
        if (isLandscape) {
            findViewById<ViewGroup>(R.id.top_bar).addView(tabScroller, 1, LinearLayout.LayoutParams(0, wrap, 1.4f)) // More than the search field.
        } else {
            (libraryView as ViewGroup).addView(tabScroller, 1, portraitTabs)
        }

        findViewById<LinearLayout>(R.id.sheet_body).orientation =
            if (isLandscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        findViewById<View>(R.id.cover_area).layoutParams =
            if (isLandscape) LinearLayout.LayoutParams(0, fill, 1f) else LinearLayout.LayoutParams(fill, 0, 1f)
        findViewById<View>(R.id.sheet_panel).layoutParams =
            if (isLandscape) LinearLayout.LayoutParams(0, wrap, 1.2f).apply { gravity = Gravity.CENTER_VERTICAL }
            else LinearLayout.LayoutParams(fill, wrap).apply {
                topMargin = -resources.getDimensionPixelSize(R.dimen.panel_overlap)
            }
        look.design.arrange(tabs, isLandscape)
    }

    private fun setUpTopBar() {
        for (each in Tab.entries) {
            val view = layoutInflater.inflate(R.layout.tab, tabs, false) as TextView
            view.setText(each.label)
            view.setOnClickListener {
                selectTab(each)
            }
            tabs.addView(view)
        }
        tabs.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> scrollToTab() } // Rotation resizes them.
        findViewById<View>(R.id.back).setOnClickListener { goBack() }
        fun openSearch(search: Page.Search) {
            goTo(search)
            searchField.setText("")
            searchField.requestFocus()
            keyboard().showSoftInput(searchField, 0)
        }
        findViewById<View>(R.id.search).setOnClickListener {
            openSearch(Page.Search("", within = (page as? Page.Detail)?.key.takeIf { inPlaylist }))
        }
        findViewById<View>(R.id.add_songs).setOnClickListener {
            (page as? Page.Detail)?.let { openSearch(Page.Search("", addTo = it.key)) }
        }
        viewMode.setOnClickListener {
            settings.edit().putBoolean("grid", !settings.getBoolean("grid", false)).apply()
            renderInPlace()
        }
        findViewById<View>(R.id.theme).setOnClickListener { chooseTheme() }
        findViewById<View>(R.id.more_options).setOnClickListener { anchor ->
            val album = (page as? Page.Detail)?.takeIf { it.tab == Tab.ALBUMS }?.key
            val queueable = showsHero
            val playlist = (page as? Page.Detail)?.takeIf { it.tab == Tab.PLAYLISTS }?.key
            showMenu(
                anchor,
                *queueItems(if (queueable) shownSongs() else emptyList()),
                if (album != null) R.string.edit_album to { edit(EditActivity.forAlbum(this, album.toLong())) } else null,
                if (playlist != null && showsHero && playlist != Playlists.FAVOURITES) R.string.change_cover to { chooseCover(playlist) } else null,
                when {
                    playlist != null -> R.string.song_order to { chooseOrder(playlist) }
                    page != null -> null // An album keeps its track order; an artist or genre, the Songs tab's.
                    else -> null // The line under the tabs sorts.
                },
                if (playlist != null && shownSongs().size > 1) R.string.edit_order to { editOrder(playlist) } else null,
                R.string.sleep_timer to ::chooseSleepTimer,
                R.string.up_next to ::openQueue
            )
        }
        searchField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable) {
                (page as? Page.Search)?.let {
                    page = it.copy(query = s.toString())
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

    /** Not every tab fits, so the open one scrolls into view. */
    private fun scrollToTab() {
        tabs.post {
            tabScroller.smoothScrollTo(tabs.getChildAt(shownTab.ordinal).left, 0)
        }
    }

    private fun setUpList() {
        list.addHeaderView(FrameLayout(this).apply {
            addView(header)
            addView(hero)
        }, null, false)
        hero.findViewById<View>(R.id.hero_play).setOnClickListener { playAll(shuffled = false) }
        hero.findViewById<View>(R.id.hero_shuffle).setOnClickListener { playAll(shuffled = true) }
        val play = header.findViewById<Button>(R.id.play_all)
        val shuffle = header.findViewById<Button>(R.id.shuffle_all)
        play.setOnClickListener { playAll(shuffled = false) }
        shuffle.setOnClickListener { playAll(shuffled = true) }
        header.findViewById<TextView>(R.id.sort_link).run {
            setOnClickListener { if (shownTab == Tab.SONGS) chooseSort() else chooseGroupSort(shownTab) }
            @Suppress("DEPRECATION") // The replacement needs Android 5.
            val icon = resources.getDrawable(R.drawable.ic_sort).mutate()
            icon.setColorFilter(currentTextColor, android.graphics.PorterDuff.Mode.SRC_IN) // Each theme's accent.
            setCompoundDrawablesWithIntrinsicBounds(null, null, icon, null)
            compoundDrawablePadding = (6 * resources.displayMetrics.density).toInt()
        }
        header.findViewById<View>(R.id.new_playlist).setOnClickListener { askForNewPlaylist { render() } }
        header.findViewById<View>(R.id.from_spotify).setOnClickListener {
            startActivity(Intent(this, SpotifyActivity::class.java))
        }
        header.findViewById<View>(R.id.refresh_photos).setOnClickListener {
            PhotoWork.refresh(this)
            val until = spotify.pausedUntil
            val text = if (until > System.currentTimeMillis()) {
                getString(R.string.photos_paused, android.text.format.DateFormat.getTimeFormat(this).format(until))
            } else getString(R.string.refreshing_photos)
            Toast.makeText(this, text, Toast.LENGTH_LONG).show()
        }
        header.findViewById<View>(R.id.photos_fetch).setOnClickListener {
            PhotoWork.setFetching(this, (it as Switch).isChecked)
            renderInPlace()
        }
        header.findViewById<View>(R.id.photos_show).setOnClickListener {
            PhotoWork.setShowing(this, (it as Switch).isChecked)
            renderInPlace()
        }
        header.findViewById<View>(R.id.photos_missing).setOnClickListener { showMissingArtists() }
        header.findViewById<View>(R.id.photos_header).setOnClickListener {
            val open = !settings.getBoolean(PHOTOS_OPEN, false)
            settings.edit().putBoolean(PHOTOS_OPEN, open).apply()
            header.findViewById<View>(R.id.photos_body).show(open)
            header.findViewById<View>(R.id.photos_arrow).animate().rotation(if (open) 180f else 0f)
        }
        hero.findViewById<View>(R.id.sync).setOnClickListener {
            val name = (page as? Page.Detail)?.key ?: return@setOnClickListener
            startActivity(Intent(this, SpotifyActivity::class.java).putExtra(SpotifyActivity.SYNC, name))
        }
        list.adapter = adapter
        peekList.addHeaderView(peekHeader, null, false)
        peekList.adapter = peekAdapter
        swipeFrame.onHold = { x, y -> if (mini.isShown && y >= mini.top) null else queueDrag(x, y) }
        swipeFrame.onDrag = { direction, x, y ->
            when {
                mini.isShown && y >= mini.top -> null // It has swipes of its own.
                (page as? Page.Search)?.hasTabs ?: (page == null) -> tabDrag(direction)
                direction == PREVIOUS -> queueDrag(x, y)
                else -> null
            }
        }
        list.setOnScrollListener(object : AbsListView.OnScrollListener {
            // An enabled fast scroller swallows taps on the three-dot buttons even while hidden.
            private val stop = Runnable { list.isFastScrollEnabled = false }

            override fun onScrollStateChanged(view: AbsListView, state: Int) {
                list.removeCallbacks(stop)
                if (state == AbsListView.OnScrollListener.SCROLL_STATE_IDLE) list.postDelayed(stop, 1500)
                else list.isFastScrollEnabled = true
            }

            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) = followHero()
        })
        list.setOnItemClickListener { _, _, position, _ ->
            val index = position - list.headerViewsCount
            when (val row = adapter.rows[index]) {
                is Row.OfGroup -> goTo(row.opens)
                is Row.OfSong -> {
                    val playlist = (page as? Page.Search)?.addTo
                    if (playlist != null) return@setOnItemClickListener pick(playlist, row.song)
                    hideKeyboard()
                    val within = (page as? Page.Search)?.within ?: return@setOnItemClickListener playFrom(shownSongs(), index)
                    val songs = songsOf(Page.Detail(Tab.PLAYLISTS, within)) // The rest of the playlist follows.
                    playFrom(songs, songs.indexOf(row.song))
                }
            }
        }
    }

    private fun newHeader(): View = layoutInflater.inflate(R.layout.header, list, false).also {
        for (id in listOf(R.id.play_all, R.id.shuffle_all)) it.findViewById<Button>(id).run {
            compoundDrawables[0].mutate().setColorFilter(currentTextColor, PorterDuff.Mode.SRC_IN)
        }
    }

    /** Sliding a song right queues it. Where there are tabs to swipe, it must be held first. */
    private fun queueDrag(x: Float, y: Float): SideDrag? {
        val position = list.pointToPosition((x - list.left).toInt(), (y - list.top).toInt())
        val song = (adapter.rows.getOrNull(position - list.headerViewsCount) as? Row.OfSong)?.song ?: return null
        val row = list.getChildAt(position - list.firstVisiblePosition)
        queueHint.layoutParams = (queueHint.layoutParams as FrameLayout.LayoutParams).apply {
            width = list.width
            height = row.height
            topMargin = list.top + row.top
            leftMargin = list.left
        }
        @Suppress("DEPRECATION") // The replacement needs Android 6.
        queueHint.compoundDrawables[2].mutate().setColorFilter(inkOn(resources.getColor(R.color.accent)), PorterDuff.Mode.SRC_IN)
        queueHint.alpha = 0.5f
        if (Build.VERSION.SDK_INT >= 18) queueHint.clipBounds = Rect()
        queueHint.show(true)
        return SideDrag(leaves = false, move = { dx ->
            row.translationX = dx
            queueHint.translationX = dx - list.width // Its right edge follows the song.
            if (Build.VERSION.SDK_INT >= 18) queueHint.clipBounds = Rect(list.width - dx.toInt(), 0, list.width, row.height)
            val enough = dx >= swipeFrame.width * QUEUE_AT
            if (enough && queueHint.alpha < 1) queueHint.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            queueHint.alpha = if (enough) 1f else 0.5f
        }, done = { went ->
            row.translationX = 0f
            queueHint.show(false)
            if (went) addToQueue(listOf(song))
        })
    }

    private fun lightTab(index: Int) {
        for (i in 0 until tabs.childCount) tabs.getChildAt(i).isSelected = i == index
    }

    private fun tabDrag(direction: Int): SideDrag? {
        val next = Tab.entries.getOrNull(shownTab.ordinal + direction)
        if (next == null || library == null) return null
        hideKeyboard()
        fill(peekHeader, peekAdapter, (page as? Page.Search)?.copy(tab = next), next)
        markPlaying(peekList, peekAdapter)
        peekList.setSelection(0)
        peekList.translationX = direction * swipeFrame.width.toFloat()
        peekList.show(true)
        val start = shownTab.ordinal
        val scroll = tabScroller.scrollX
        val nextScroll = tabs.getChildAt(next.ordinal).left.coerceIn(0, maxOf(0, tabs.width - tabScroller.width))
        return SideDrag(leaves = true, move = { dx ->
            val part = -dx / swipeFrame.width
            tabMarker?.place(start + part)
            lightTab((start + part).roundToInt())
            tabScroller.scrollTo(between(scroll, nextScroll, abs(part)).roundToInt(), 0)
            list.translationX = dx
            message.translationX = dx
            peekList.translationX = dx + direction * swipeFrame.width
        }, done = { went ->
            list.translationX = 0f
            message.translationX = 0f
            peekList.show(false)
            if (went) selectTab(next)
        })
    }

    private fun setUpSheet() {
        look.design.setUp(slider)
        slider.onOpening = {
            hideKeyboard()
            if (panel != Panel.COVER) showPanel(Panel.COVER) // Coming back always shows the cover; openQueue asks for the list after.
            // A restored song has no known length until it is prepared.
            controller?.run { if (playbackState == Player.STATE_IDLE) prepare() }
        }
        mini.setOnClickListener { slider.move(open = true) }
        findViewById<View>(R.id.close).setOnClickListener { slider.move(open = false) }
        findViewById<View>(R.id.sleep).setOnClickListener { chooseSleepTimer() }
        queueButton.setOnClickListener { togglePanel(Panel.QUEUE) }
        findViewById<View>(R.id.lyrics).setOnClickListener { togglePanel(Panel.LYRICS) }
        lyricsList.onPick = { controller?.seekTo(it) }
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
        addTo.setOnClickListener { currentId()?.let(::choosePlaylists) }
        coverSwiper = SongSwiper(
            findViewById(R.id.cover_frame), largeCover, coverPeek, null,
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
        miniFrame.setOnClickListener { slider.move(open = true) }
        val tap = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapUp(e: MotionEvent) = miniFrame.performClick()
        })
        miniSwiper = SongSwiper(
            miniFrame, findViewById(R.id.mini_song), findViewById(R.id.mini_peek), tap,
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
        attach(PlaybackService.player(this))
        showPlayerIfRequested()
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
        playlists = Playlists(this) // SpotifyActivity may have added one.
        if (library != null && shownTab == Tab.PLAYLISTS) renderInPlace()
        onScreen = true
        photoTicker.removeCallbacks(countPhotos)
        photoTicker.postDelayed(countPhotos, 5000)
        refresh()
        controls.show()
        showCurrent()
        fillQueue()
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
        slider.move(open = true, animate = false)
    }

    override fun onDestroy() {
        controller?.removeListener(playerListener)
        controls.player = null
        mini.player = null
        covers.close()
        photos.close()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        refresh()
    }

    /** Android 4.0 has no permission for reading music: every app may. */
    private fun hasPermission() = Build.VERSION.SDK_INT < 16 ||
        packageManager.checkPermission(permission, packageName) == PackageManager.PERMISSION_GRANTED

    /** Runs on every return to the app, so newly copied files show up. */
    private fun refresh(edited: Boolean = false) {
        if (!hasPermission()) {
            library = null
            return render()
        }
        val known = library?.songs
        thread {
            val songs = loadAllSongs(contentResolver)
            if (songs == known && !edited) return@thread // Edited covers and genres do not show in the songs.
            val first = Library(songs)
            show(first)
            first.albums // Sorted here, off the screen, before anyone opens those tabs.
            first.artists
            show(first.withGenres(loadGenres(contentResolver, songs))) // Slower, so it follows on.
        }
    }

    private fun show(loaded: Library) = runOnUiThread {
        if (!isGone()) {
            library = loaded
            // An edit can leave an open album or artist without songs.
            while ((page as? Page.Detail)?.let { open ->
                    open.tab in listOf(Tab.ALBUMS, Tab.ARTISTS) && groups(open.tab).none { it.key == open.key }
                } == true) goBack()
            render()
            fillQueue()
            fillLyrics()
        }
    }

    // endregion
    // region Pages

    /** The open tab, or the one search is looking in. */
    private val shownTab get() = (page as? Page.Search)?.tab ?: tab

    private fun selectTab(next: Tab) {
        val search = page as? Page.Search ?: return showTab(next)
        page = search.copy(tab = next)
        render()
        scrollTo(0, 0)
    }

    /** Where each tab was left, so going back to it lands there again. */
    private val tabPlaces = HashMap<Tab, Place>()

    /** The same tab again (after a new sort) starts at the top. */
    private fun showTab(next: Tab) {
        hideKeyboard()
        val here = if (page == null) Place(null, list.firstVisiblePosition, list.getChildAt(0)?.top ?: 0)
        else history.firstOrNull { it.page == null }
        here?.let { tabPlaces[tab] = it }
        val place = if (next == tab && page == null) null else tabPlaces[next]
        history.clear()
        tab = next
        page = null
        render()
        scrollTo(place?.row ?: 0, place?.offset ?: 0)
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
        slider.move(open = false)
        goTo(Page.Detail(Tab.ALBUMS, song.albumId.toString()))
    }

    private fun openArtist(song: Song) {
        fun open(name: String) {
            slider.move(open = false)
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
        sheetOpen && panel != Panel.COVER -> showPanel(Panel.COVER)
        sheetOpen -> slider.move(open = false)
        history.isNotEmpty() -> goBack()
        else -> super.onBackPressed()
    }

    private fun groups(of: Tab): List<Group> = library?.run {
        when (of) {
            Tab.ARTISTS -> groupSort(of).apply(artists)
            Tab.ALBUMS -> groupSort(of).apply(albums)
            Tab.GENRES -> groupSort(of).apply(genres)
            Tab.PLAYLISTS -> playlists.names.map { name ->
                Group(name, playlistTitle(name), null, playlistSongs(name, byId))
            }.partition { it.key == Playlists.FAVOURITES }.let { (pinned, rest) -> pinned + groupSort(of).apply(rest) }
            Tab.SONGS -> emptyList()
        }
    }.orEmpty()

    /** Each tab keeps its own. */
    private fun groupSort(tab: Tab) = GroupSort.entries.getOrNull(settings.getInt("sort_${tab.name}", 0)) ?: GroupSort.NAME

    private fun chooseGroupSort(tab: Tab) {
        val options = GroupSort.menu.filter { tab == Tab.ALBUMS || !it.albumsOnly }
        AlertDialog.Builder(this)
            .setTitle(R.string.sort_by_group)
            .setSingleChoiceItems(options.map { getString(it.label) }.toTypedArray(), options.indexOf(groupSort(tab))) { dialog, which ->
                settings.edit().putInt("sort_${tab.name}", options[which].ordinal).apply()
                showTab(tab)
                dialog.dismiss()
            }
            .show()
    }

    private fun rowsOf(tab: Tab, groups: List<Group>, short: Boolean) = groups.map { group ->
        val count = resources.getQuantityString(R.plurals.song_count, group.songs.size, group.songs.size)
        val subtitle =
            if (tab == Tab.ALBUMS) {
                // Sorted by year, the year shows why an album is where it is.
                val year = yearOf(group)?.takeIf { groupSort(tab).albumsOnly }
                (if (year != null) "$year • " else "") +
                    (group.artist ?: getString(R.string.various_artists)) + if (short) "" else " • $count"
            }
            else count
        val cover =
            if (tab == Tab.PLAYLISTS) playlists.picture(group.key) ?: playlistCover(playlists.design(group.key), null, group.songs, heart = group.key == Playlists.FAVOURITES)
            else group.songs.firstOrNull()?.artUri
        Row.OfGroup(group.title, subtitle, cover, Page.Detail(tab, group.key), tab == Tab.PLAYLISTS && playlists.source(group.key) != null, hasMenu = !(group.key == Playlists.FAVOURITES && group.songs.isEmpty()))
    }

    private fun rowsFor(page: Page?, tab: Tab): List<Row> {
        val library = library ?: return emptyList()
        return when (page) {
            null ->
                if (tab == Tab.SONGS) sort.apply(library.songs).map { Row.OfSong(it) }
                else rowsOf(tab, groups(tab), short = showsTiles(tab))
            is Page.Detail -> groups(page.tab).find { it.key == page.key }?.songs.orEmpty().map { Row.OfSong(it) }
            is Page.Search ->
                if (page.within != null) songsOf(Page.Detail(Tab.PLAYLISTS, page.within))
                    .let { if (page.query.isBlank()) it else it.matching(page.query, Song::searchKey) }.map { Row.OfSong(it) }
                else if (page.addTo != null && page.query.isBlank()) library.songs.map { Row.OfSong(it) }
                else if (page.tab == Tab.SONGS) library.search(page.query).map { Row.OfSong(it) }
                else rowsOf(page.tab, groups(page.tab).matching(page.query) { it.searchKey }, short = false)
        }
    }

    /** The current song and what follows it, in the order it will really play. */
    private fun upNext(): List<Row.OfSong> {
        val library = library ?: return emptyList()
        val player = controller ?: return emptyList()
        if (player.mediaItemCount == 0) return emptyList()
        // shortcut: shows the next 200 songs, raise it if anyone scrolls that far.
        return generateSequence(player.currentMediaItemIndex) { index ->
            player.nextIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled).takeIf { it != INDEX_UNSET }
        }.take(200).mapNotNull { index ->
            library.byId[player.getMediaItemAt(index).mediaId]?.let { Row.OfSong(it, index) }
        }.toList()
    }

    private fun shownSongs() = adapter.rows.filterIsInstance<Row.OfSong>().map { it.song }

    /** Renders with the same songs or tiles on top, however many fit side by side now. */
    private fun renderInPlace() {
        val before = adapter.columns
        val line = list.firstVisiblePosition - list.headerViewsCount
        render()
        if (adapter.columns != before && line >= 0) {
            scrollTo(line * before / adapter.columns + list.headerViewsCount, 0)
        }
    }

    private val inPlaylist get() = library != null && (page as? Page.Detail)?.tab == Tab.PLAYLISTS

    private val showsHero get() = inPlaylist || library != null && (page as? Page.Detail)?.tab == Tab.ALBUMS || onArtist

    /** Android 4 cannot lift the top bar above the list, so there the cover starts below it. */
    private val heroBehindBar get() = (inPlaylist || library != null && (page as? Page.Detail)?.tab == Tab.ALBUMS) && Build.VERSION.SDK_INT >= 21

    /** The cover is cut to fit: sideways, or on a short screen. Its name then goes beside it, not on it. */
    private val coverCut get() = isLandscape || resources.displayMetrics.run { heightPixels / 2 < widthPixels }

    /** The picture stays clear of the top bar here: Spotify wants nothing on top of its photos. */
    private val onArtist get() = library != null && (page as? Page.Detail)?.tab == Tab.ARTISTS

    /** Lets the big cover run up behind the top bar and the clock. */
    private fun arrangeHero() {
        val up = if (heroBehindBar) statusBar else 0
        val bar = topBarHeight + up
        libraryView.setPadding(libraryView.paddingLeft, statusBar - up, libraryView.paddingRight, libraryView.paddingBottom)
        topBar.setPadding(topBar.paddingLeft, up, topBar.paddingRight, 0)
        topBar.layoutParams = topBar.layoutParams.apply { height = bar }
        if (Build.VERSION.SDK_INT >= 21) topBar.translationZ = if (heroBehindBar) 1f else 0f
        val content = list.parent as View
        content.layoutParams = (content.layoutParams as LinearLayout.LayoutParams).apply {
            topMargin = if (heroBehindBar) -bar else 0
            height = if (heroBehindBar) bar else 0 // The bar's share comes on top, or the list would end too early.
        }
        if (!heroBehindBar) {
            heroCover.translationY = 0f
            @Suppress("DEPRECATION") topBar.setBackgroundDrawable(null)
            pageTitle.alpha = 1f
            tintTopBar(null)
        } else followHero()
    }

    /** The cover moves slower than the list, and the top bar fills in as it leaves. */
    private fun followHero() {
        if (!heroBehindBar) return
        val cover = heroCover
        val gone = when {
            list.firstVisiblePosition > 0 -> 1f
            cover.height == 0 -> 0f
            else -> {
                val scrolled = -(list.getChildAt(0)?.top ?: 0)
                cover.translationY = scrolled * 0.35f
                heroShade.translationY = scrolled.toFloat() // Stays behind the buttons.
                (scrolled.toFloat() / (cover.height - topBar.height)).coerceIn(0f, 1f)
            }
        }
        val filled = ((gone - 0.75f) * 4).coerceAtLeast(0f)
        @Suppress("DEPRECATION") // The replacement needs Android 6.
        val ground = resources.getColor(R.color.ground) and 0xFFFFFF
        topBar.setBackgroundColor(ground or ((filled * 255).toInt() shl 24))
        pageTitle.alpha = filled
        tintTopBar(if (filled < 0.5f) Color.WHITE else null)
    }

    private fun tintTopBar(colour: Int?) {
        for (id in listOf(R.id.back, R.id.add_songs, R.id.search, R.id.more_options)) findViewById<ImageButton>(id).run {
            if (colour == null) clearColorFilter() else setColorFilter(colour)
        }
    }

    private fun fillPlaylistHero(playlist: Group) {
        val picture = playlists.picture(playlist.key)
        hero.findViewById<TextView>(R.id.hero_title).run {
            text = playlist.title
            show(coverCut || picture != null) // Otherwise the cover has it.
        }
        hero.findViewById<TextView>(R.id.hero_artist).run {
            val isEmpty = playlist.songs.isEmpty()
            isSingleLine = !isEmpty
            text = if (isEmpty) getString(R.string.empty_playlist)
            else resources.getQuantityString(R.plurals.song_count, playlist.songs.size, playlist.songs.size)
            isClickable = false
        }
        for (id in listOf(R.id.hero_play, R.id.hero_shuffle)) hero.findViewById<View>(id).show(playlist.songs.isNotEmpty())
        hero.findViewById<View>(R.id.sync).show(playlists.source(playlist.key) != null)
        // Sideways or on a short screen only the middle of the cover shows, so the name would be cut off.
        val cover = picture ?: playlistCover(playlists.design(playlist.key), playlist.title.takeIf { !coverCut }, playlist.songs, heart = playlist.key == Playlists.FAVOURITES)
        val size = resources.displayMetrics.run { minOf(widthPixels, heightPixels) }
        hero.findViewById<ImageView>(R.id.hero_cover).run {
            covers.into(this, cover, size)
            val locked = playlist.key == Playlists.FAVOURITES // Its cover is always its own.
            setOnClickListener(if (locked) null else View.OnClickListener { chooseCover(playlist.key) })
            isClickable = !locked
            contentDescription = if (locked) playlist.title else "${playlist.title}, ${getString(R.string.change_cover)}"
            if (Build.VERSION.SDK_INT >= 16) importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
    }

    /** A song's cover, until there is a photo. */
    private fun fillArtistHero(artist: Group) {
        hero.findViewById<View>(R.id.sync).show(false)
        for (id in listOf(R.id.hero_play, R.id.hero_shuffle)) hero.findViewById<View>(id).show(true)
        hero.findViewById<View>(R.id.hero_title).show(false) // The top bar has it.
        hero.findViewById<TextView>(R.id.hero_artist).run {
            isSingleLine = true
            text = resources.getQuantityString(R.plurals.song_count, artist.songs.size, artist.songs.size)
            isClickable = false
        }
        heroCover.isClickable = false
        if (Build.VERSION.SDK_INT >= 16) heroCover.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        covers.into(heroCover, artist.songs[0].artUri, COVER_SIZE)
        val open = page
        // The small one is often here already, but may also come last.
        var isSharp = false
        for (size in listOf(COVER_SIZE, null)) photos.load(artist.title, size, { page == open && !isSharp }) { photo ->
            isSharp = size == null
            heroCover.tag = photo.link // So the song's cover does not come over it.
            heroCover.setImageBitmap(photo.picture)
            hero.findViewById<View>(R.id.hero_source).run {
                show(true)
                setOnClickListener {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, photo.link))
                    } catch (_: ActivityNotFoundException) {
                        toast(getString(R.string.no_browser))
                    }
                }
            }
        }
    }

    private fun fillHero(album: Group) {
        hero.findViewById<View>(R.id.sync).show(false)
        for (id in listOf(R.id.hero_play, R.id.hero_shuffle)) hero.findViewById<View>(id).show(true)
        hero.findViewById<TextView>(R.id.hero_title).run {
            text = album.title
            show(true)
        }
        hero.findViewById<TextView>(R.id.hero_artist).run {
            isSingleLine = true
            val count = resources.getQuantityString(R.plurals.song_count, album.songs.size, album.songs.size)
            text = "${album.artist ?: getString(R.string.various_artists)} • $count"
            setOnClickListener { album.artist?.let { goTo(Page.Detail(Tab.ARTISTS, it.lowercase())) } }
            isClickable = album.artist != null
        }
        hero.findViewById<ImageView>(R.id.hero_cover).run {
            covers.into(this, album.songs[0].artUri, COVER_SIZE)
            isClickable = false
            if (Build.VERSION.SDK_INT >= 16) importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }

    /** Puts a page in a list. The peeking tab uses this too. */
    private fun fill(header: View, adapter: RowAdapter, page: Page?, tab: Tab) {
        val rows = rowsFor(page, tab)
        adapter.columns =
            if (page == null && showsTiles(tab)) (resources.configuration.screenWidthDp / 160).coerceAtLeast(2) else 1
        adapter.rows = rows
        val songs = rows.size.takeIf { rows.firstOrNull() is Row.OfSong } ?: 0
        val playable = songs > 0 && page !is Page.Search
        header.findViewById<View>(R.id.play_buttons).show(playable)
        val sortable = page == null && library != null
        header.findViewById<TextView>(R.id.count).run {
            show(playable && !sortable) // The sort line counts them there.
            text = resources.getQuantityString(R.plurals.song_count, songs, songs)
        }
        header.findViewById<View>(R.id.sort_row).show(sortable)
        if (sortable) {
            val kind = when (tab) {
                Tab.SONGS -> R.plurals.song_count
                Tab.PLAYLISTS -> R.plurals.playlist_count
                Tab.ARTISTS -> R.plurals.artist_count
                Tab.ALBUMS -> R.plurals.album_count
                Tab.GENRES -> R.plurals.genre_count
            }
            header.findViewById<TextView>(R.id.sort_count).text = resources.getQuantityString(kind, rows.size, rows.size)
            val (label, short) = if (tab == Tab.SONGS) sort.label to sort.short else groupSort(tab).run { label to short }
            header.findViewById<TextView>(R.id.sort_link).run {
                text = getString(short)
                contentDescription = getString(R.string.sorted_by_spoken, getString(label))
            }
        }
        val photoControls = page == null && tab == Tab.ARTISTS && library != null && spotify.loggedIn
        val fetching = photoControls && PhotoWork.fetching(this)
        header.findViewById<View>(R.id.photo_controls).show(photoControls)
        val open = settings.getBoolean(PHOTOS_OPEN, false)
        header.findViewById<View>(R.id.photos_body).show(open)
        header.findViewById<View>(R.id.photos_arrow).rotation = if (open) 180f else 0f
        // While fetching, the last count stays until the next one is in: a count already running skips a new one.
        if (!fetching) header.findViewById<TextView>(R.id.photos_summary).setText(R.string.photos_stopped)
        header.findViewById<Switch>(R.id.photos_fetch).isChecked = fetching
        header.findViewById<Switch>(R.id.photos_show).run {
            show(fetching)
            isChecked = PhotoWork.showing(this@MainActivity)
        }
        header.findViewById<View>(R.id.photos_status).show(fetching)
        if (fetching) fillPhotoCount(header)
        for (id in listOf(R.id.new_playlist, R.id.from_spotify)) {
            header.findViewById<View>(id).show(page == null && tab == Tab.PLAYLISTS && library != null)
        }
    }

    private fun fillPhotoCount(header: View) {
        val summary = header.findViewById<TextView>(R.id.photos_summary)
        photos.progress(library?.artists?.map { it.title } ?: return) { checked, missing ->
            val all = library?.artists?.size ?: 0
            missingArtists = missing
            header.findViewById<ProgressBar>(R.id.photos_bar).run {
                max = all.coerceAtLeast(1)
                progress = checked
            }
            summary.text = getString(R.string.photos_checked, checked, all)
            header.findViewById<TextView>(R.id.photos_missing).run {
                visibility = if (missing.isEmpty()) View.INVISIBLE else View.VISIBLE // Keeps Refresh on the right.
                text = resources.getQuantityString(R.plurals.photos_missing, missing.size, missing.size)
            }
        }
    }

    /** Counts again every few seconds while the photo card is on screen, so the fetching can be watched. */
    private val photoTicker = Handler(Looper.getMainLooper())
    private val countPhotos = object : Runnable {
        override fun run() {
            val card = header.findViewById<View>(R.id.photo_controls)
            if (card.isShown && page == null && tab == Tab.ARTISTS && PhotoWork.fetching(this@MainActivity)) fillPhotoCount(header)
            if (onScreen) photoTicker.postDelayed(this, 5000)
        }
    }

    /** Whether the Artists tab's photo card is open, past its title row. */
    private val PHOTOS_OPEN = "photos_open"

    /** Artists Spotify has nobody of that name for, from the last count. */
    private var missingArtists = emptyList<String>()

    private fun showMissingArtists() {
        if (missingArtists.isEmpty()) return
        val names = missingArtists
        AlertDialog.Builder(this)
            .setTitle(R.string.photos_missing_title)
            .setItems((listOf(getString(R.string.photos_missing_note)) + names).toTypedArray()) { _, which ->
                if (which > 0) findOnSpotify(names[which - 1])
            }
            .show()
    }

    /** Lets the person search Spotify under another spelling, or say there is no photo to find. */
    private fun findOnSpotify(artist: String) {
        val field = EditText(this).apply {
            setText(artist)
            setSingleLine()
            setSelection(text.length)
        }
        val gap = (20 * resources.displayMetrics.density).toInt()
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.photos_find_title, artist))
            .setView(FrameLayout(this).apply {
                setPadding(gap, gap / 2, gap, 0)
                addView(field)
            })
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.photos_none) { _, _ -> pickPhoto(artist, null) }
            .setPositiveButton(R.string.photos_search) { _, _ -> searchSpotify(artist, field.text.toString().trim()) }
            .show()
    }

    private fun searchSpotify(artist: String, query: String) {
        if (query.isEmpty()) return
        Toast.makeText(this, R.string.photos_searching, Toast.LENGTH_SHORT).show()
        thread {
            val found = runCatching { spotify.artists(query) }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                val choices = found.getOrElse { return@runOnUiThread complain(it) }
                if (choices.isEmpty()) {
                    return@runOnUiThread Toast.makeText(this, getString(R.string.photos_none_found, query), Toast.LENGTH_LONG).show()
                }
                val labels = choices.map {
                    if (it.followers <= 0) it.name
                    else getString(R.string.photos_choice, it.name, java.text.NumberFormat.getInstance().format(it.followers))
                }
                AlertDialog.Builder(this)
                    .setTitle(getString(R.string.photos_pick_title, artist))
                    .setItems(labels.toTypedArray()) { _, which -> pickPhoto(artist, choices[which].page) }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }
    }

    private fun pickPhoto(artist: String, page: ArtistPage?) = thread {
        val saved = runCatching { ArtistPhotos.pick(this, artist, page) }
        runOnUiThread {
            if (isFinishing) return@runOnUiThread
            saved.exceptionOrNull()?.let { return@runOnUiThread complain(it) }
            photos.forget(artist)
            renderInPlace()
            val text = if (page == null) R.string.photos_none_saved else R.string.photos_picked
            Toast.makeText(this, getString(text, artist), Toast.LENGTH_LONG).show()
        }
    }

    private fun complain(problem: Throwable) {
        val until = spotify.pausedUntil
        val text = when {
            problem is HttpError && problem.code == 429 && until > System.currentTimeMillis() ->
                getString(R.string.too_many_until, android.text.format.DateFormat.getTimeFormat(this).format(until))
            problem is LoggedOut -> getString(R.string.log_in_again)
            else -> getString(R.string.offline)
        }
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    private fun showsTiles(tab: Tab) = tab in TILED && settings.getBoolean("grid", false)

    private fun render() {
        val page = page
        val asTiles = showsTiles(tab)
        viewMode.show(page == null && tab in TILED)
        viewMode.setImageResource(if (asTiles) R.drawable.ic_list else R.drawable.ic_grid)
        viewMode.contentDescription = getString(if (asTiles) R.string.show_list else R.string.show_grid)
        val addingTo = (page as? Page.Search)?.addTo
        adapter.picked = addingTo?.let { playlists[it].toSet() }
        adapter.numbered = library != null && (page as? Page.Detail)?.tab == Tab.ALBUMS
        fill(header, adapter, page, tab)
        val rows = adapter.rows
        header.show(!showsHero)
        hero.show(showsHero)
        heroShade.show(heroBehindBar)
        // An artist's photo, and any cover on a short screen, shows whole, smaller, rather than its middle.
        heroCover.scaleType = if (onArtist || coverCut) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
        // Beside a smaller cover the page's own colour shows, not the dark one meant for a missing cover.
        if (coverCut && !onArtist) heroCover.setBackgroundColor(0) else heroCover.setBackgroundResource(R.color.no_cover)
        hero.findViewById<View>(R.id.hero_source).show(false)
        if (showsHero) (page as Page.Detail).let { open ->
            groups(open.tab).find { it.key == open.key }
                ?.let(when (open.tab) { Tab.ALBUMS -> ::fillHero; Tab.ARTISTS -> ::fillArtistHero; else -> ::fillPlaylistHero })
        }
        arrangeHero()

        val searching = page is Page.Search
        pageTitle.text = when (page) {
            null -> getString(R.string.library)
            is Page.Detail -> groups(page.tab).find { it.key == page.key }?.title
            is Page.Search -> null
        }
        pageTitle.show(!searching && !(isLandscape && page == null))
        searchField.show(searching)
        searchField.setHint(when {
            addingTo != null -> R.string.add_songs_hint
            (page as? Page.Search)?.within != null -> R.string.search_within_hint
            else -> R.string.search_hint
        })
        findViewById<View>(R.id.add_songs).show(inPlaylist)
        findViewById<View>(R.id.search).show(!searching)
        findViewById<View>(R.id.back).show(page != null)
        findViewById<View>(R.id.theme).show(page == null) // Elsewhere the title or search needs the room.
        tabScroller.show(page == null || (page as? Page.Search)?.hasTabs == true)
        lightTab(shownTab.ordinal)
        tabMarker?.moveTo(shownTab.ordinal)
        scrollToTab()

        val problem = when {
            !hasPermission() -> R.string.need_permission
            library == null -> R.string.loading_music
            rows.isNotEmpty() || searching && (page as Page.Search).query.isBlank() -> 0
            library!!.songs.isEmpty() -> R.string.no_songs
            searching -> R.string.no_matches
            page is Page.Detail -> 0 // An empty playlist says so under its cover.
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
        is Row.OfGroup -> if (row.opens.tab == Tab.ALBUMS) showMenu(
            anchor,
            *queueItems(songsOf(row.opens)),
            R.string.edit_album to { edit(EditActivity.forAlbum(this, row.opens.key.toLong())) }
        ) else showMenu(
            anchor,
            *queueItems(songsOf(row.opens)),
            if (row.opens.key == Playlists.FAVOURITES) null else R.string.change_cover to { chooseCover(row.opens.key) },
            *(if (row.opens.key == Playlists.FAVOURITES) emptyArray() else arrayOf<Pair<Int, () -> Unit>?>(
                R.string.rename to { askForRename(row.title) },
                R.string.delete to { confirmDelete(row.title) }
            ))
        )
        is Row.OfSong -> {
            val playlist = (page as? Page.Search)?.addTo
            if (playlist != null) pick(playlist, row.song) else showSongMenu(anchor, row.song, row.queueIndex)
        }
    }

    private fun songsOf(page: Page.Detail) = groups(page.tab).find { it.key == page.key }?.songs.orEmpty()

    private fun queueItems(songs: List<Song>): Array<Pair<Int, () -> Unit>?> =
        if (songs.isEmpty()) emptyArray()
        else arrayOf(R.string.play_next to { playNext(songs) }, R.string.add_to_queue to { addToQueue(songs) })

    /** Puts the song in the playlist, or takes it out again. */
    private fun pick(playlist: String, song: Song) {
        playlists.mark(playlist, song.id, song.id !in playlists[playlist])
        adapter.picked = playlists[playlist].toSet()
        showCurrent()
    }

    private fun showSongMenu(anchor: View, song: Song, queueIndex: Int) {
        val openPlaylist = (page as? Page.Search)?.within ?: (page as? Page.Detail)?.takeIf { it.tab == Tab.PLAYLISTS }?.key
        val isFavourite = song.id in playlists[Playlists.FAVOURITES]
        val queued = if (queueIndex < 0) emptyList() else upNext()
        // Only on the playlist's own page, where the whole list shows.
        val custom = (page as? Page.Detail)?.key
            ?.takeIf { queueIndex < 0 && openPlaylist == it && playlists.order(it) == SongOrder.CUSTOM }
        val shown = if (custom == null) emptyList() else shownSongs()
        val at = shown.indexOf(song)
        fun moveTo(place: Int): () -> Unit = {
            playlists.move(custom!!, song.id, place)
            render()
        }
        val place = queued.indexOfFirst { it.queueIndex == queueIndex }
        showMenu(
            anchor,
            if (queueIndex < 0) R.string.play_next to { playNext(listOf(song)) } else null,
            if (queueIndex < 0) R.string.add_to_queue to { addToQueue(listOf(song)) } else null,
            if (place > 1) R.string.move_up to { moveQueued(place, place - 1) } else null,
            if (place in 1 until queued.lastIndex) R.string.move_down to { moveQueued(place, place + 1) } else null,
            if (at > 0) R.string.move_up to moveTo(at - 1) else null,
            if (at >= 0 && at < shown.lastIndex) R.string.move_down to moveTo(at + 1) else null,
            if (at > 1) R.string.move_to_top to moveTo(0) else null,
            if (at >= 0 && at < shown.lastIndex - 1) R.string.move_to_bottom to moveTo(shown.lastIndex) else null,
            if (queueIndex >= 0 && queueIndex != controller?.currentMediaItemIndex) {
                R.string.remove_from_queue to { controller?.removeMediaItem(queueIndex) ?: Unit }
            } else null,
            (if (isFavourite) R.string.remove_favourite else R.string.add_favourite) to { toggleFavourite(song.id) },
            R.string.add_to_playlist to { choosePlaylists(song.id) },
            if (openPlaylist != null && openPlaylist != Playlists.FAVOURITES) {
                R.string.remove_from_playlist to {
                    playlists.remove(openPlaylist, song.id)
                    render()
                }
            } else null,
            R.string.go_to_album to { openAlbum(song) },
            if (song.artists.isNotEmpty()) R.string.go_to_artist to { openArtist(song) } else null,
            R.string.edit_song to { edit(EditActivity.forSong(this, song)) }
        )
    }

    @Suppress("DEPRECATION") // The replacement is a whole library.
    private fun edit(intent: Intent) = startActivityForResult(intent, 0)

    @Deprecated("The replacement is a whole library")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (result != RESULT_OK) return
        if (request != PICTURE) return refresh(edited = true)
        val uri = data?.data ?: return
        val playlist = pictureFor ?: return
        thread { // Pictures may come from slow places.
            val picture = runCatching { jpeg(readPicture(this, uri)) }
                .onFailure { Log.w("MainActivity", "Could not read $uri", it) }.getOrNull()
            runOnUiThread {
                if (isGone()) return@runOnUiThread
                if (picture == null) return@runOnUiThread toast(getString(R.string.bad_picture))
                if (playlist in playlists) playlists.setPicture(playlist, picture)
                renderInPlace()
            }
        }
    }

    private fun toggleFavourite(id: String) {
        val favourites = Playlists.FAVOURITES
        if (id in playlists[favourites]) playlists.remove(favourites, id) else playlists.add(favourites, id)
        if (tab == Tab.PLAYLISTS || page is Page.Detail) render() else showCurrent()
    }

    /** Every playlist, with a tick where the song is in it. Nothing changes before Done. */
    private fun choosePlaylists(id: String, ticked: Set<String> = playlists.names.filter { id in playlists[it] }.toSet()) {
        val names = playlists.names
        val ticks = BooleanArray(names.size) { names[it] in ticked }
        AlertDialog.Builder(this)
            .setTitle(R.string.add_to_playlist)
            .setMultiChoiceItems(names.map(::playlistTitle).toTypedArray(), ticks) { _, which, tick -> ticks[which] = tick }
            .setNeutralButton(R.string.new_playlist) { _, _ ->
                askForNewPlaylist { choosePlaylists(id, names.filterIndexed { i, _ -> ticks[i] }.toSet() + it) }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.done) { _, _ ->
                names.forEachIndexed { i, name -> playlists.mark(name, id, ticks[i]) }
                render()
            }
            .show()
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

    /** All designs, in the colours of this playlist. */
    private fun chooseCover(name: String) {
        val songs = groups(Tab.PLAYLISTS).find { it.key == name }?.songs ?: return
        val edge = (6 * resources.displayMetrics.density).toInt()
        val size = (100 * resources.displayMetrics.density).toInt()
        @Suppress("DEPRECATION") // The replacement needs Android 6.
        val accent = resources.getColor(R.color.accent)
        val hasPicture = playlists.picture(name) != null
        val grid = GridView(this).apply {
            numColumns = 3
            setPadding(edge * 2, edge * 2, edge * 2, edge)
            clipToPadding = false
        }
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = PlaylistDesign.entries.size
            override fun getItem(position: Int) = PlaylistDesign.entries[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, old: View?, parent: ViewGroup) =
                (old as TileCover? ?: TileCover(this@MainActivity, null)).apply {
                    val design = getItem(position)
                    setPadding(edge, edge, edge, edge)
                    setBackgroundColor(if (!hasPicture && design == playlists.design(name)) accent else 0)
                    contentDescription = getString(design.label)
                    covers.into(this, playlistCover(design, null, songs), size)
                }
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.change_cover)
            .setView(grid)
            .setNeutralButton(R.string.own_picture) { _, _ ->
                pictureFor = name
                @Suppress("DEPRECATION") // The replacement is a whole library.
                startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), PICTURE)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        grid.setOnItemClickListener { _, _, position, _ ->
            dialog.dismiss()
            playlists.setDesign(name, PlaylistDesign.entries[position])
            renderInPlace()
        }
    }

    /** In the order chosen for the playlist. */
    private fun playlistSongs(name: String, byId: Map<String, Song>): List<Song> = when (playlists.order(name)) {
        SongOrder.NAME -> playlists[name].mapNotNull(byId::get).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        SongOrder.OLDEST -> playlists[name].mapNotNull(byId::get)
        SongOrder.NEWEST -> playlists[name].asReversed().mapNotNull(byId::get)
        SongOrder.CUSTOM -> playlists.arranged(name).mapNotNull(byId::get)
    }

    /** Drag songs into place; Save makes it the playlist's custom order. */
    private fun editOrder(playlist: String) {
        val songs = OrderAdapter(RowAdapter(covers, photos, thumbnail, look.design, { _, _ -> }), shownSongs())
        val list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = songs
            songs.dragger.attachToRecyclerView(this)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.edit_order)
            .setView(list)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.save) { _, _ ->
                playlists.arrange(playlist, songs.songs.map { it.id })
                render()
            }
            .show()
    }

    private fun chooseOrder(playlist: String) {
        AlertDialog.Builder(this)
            .setTitle(R.string.song_order)
            .setSingleChoiceItems(
                SongOrder.entries.map { getString(it.label) }.toTypedArray(), playlists.order(playlist).ordinal
            ) { dialog, which ->
                playlists.setOrder(playlist, SongOrder.entries[which])
                if (SongOrder.entries[which] == SongOrder.CUSTOM) toast(getString(R.string.custom_order_hint))
                dialog.dismiss()
                render()
            }
            .show()
    }

    private fun chooseSort() {
        AlertDialog.Builder(this)
            .setTitle(R.string.sort_by)
            .setSingleChoiceItems(
                Sort.menu.map { getString(it.label) }.toTypedArray(), Sort.menu.indexOf(sort)
            ) { dialog, which ->
                sort = Sort.menu[which]
                showTab(Tab.SONGS)
                dialog.dismiss()
            }
            .show()
    }

    private fun chooseTheme() {
        AlertDialog.Builder(this)
            .setTitle(R.string.theme)
            .setSingleChoiceItems(
                Look.entries.map { getString(it.label) }.toTypedArray(), look.ordinal
            ) { dialog, which ->
                dialog.dismiss()
                if (which == look.ordinal) return@setSingleChoiceItems
                switchTo(Look.entries[which])
            }
            .show()
    }

    /** Rebuilds the views in place: recreate() would load everything again and flash black. */
    private fun switchTo(next: Look) {
        Look.save(this, next)
        val row = list.firstVisiblePosition
        controls.player = null
        mini.player = null
        wear(next)
        window.setBackgroundDrawableResource(R.color.ground)
        @Suppress("DEPRECATION") // The replacement needs Android 6.
        if (Build.VERSION.SDK_INT >= 21) window.statusBarColor = resources.getColor(R.color.status_bar)
        shownCover = null
        panel = Panel.COVER
        lyricsOf = null
        setUpScreen()
        render()
        scrollTo(row, 0)
        controller?.let(::attach)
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

        override fun onTimelineChanged(reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            fillQueue()
            if (onScreen) showCurrent() // Its name or cover may have been edited.
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = fillQueue()

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
            look.design.showPlaying(sheet, playWhenReady)

        override fun onIsPlayingChanged(isPlaying: Boolean) = showMoving()

        override fun onPlayerError() = toast(getString(R.string.cannot_play))
    }

    private fun showMoving() {
        val moving = controller?.isPlaying == true
        adapter.setMoving(list, moving)
        queueAdapter.looks.setMoving(queueList, moving)
    }

    private fun currentId() = controller?.currentMediaItem?.mediaId

    private fun currentSong() = library?.byId?.get(currentId())

    private fun openQueue() {
        if (currentId() == null) return toast(getString(R.string.empty_queue))
        slider.move(open = true)
        showPanel(Panel.QUEUE)
    }

    private fun togglePanel(next: Panel) = showPanel(if (panel == next) Panel.COVER else next)

    /** Swaps the cover for the list of coming songs or the words, and back. */
    private fun showPanel(next: Panel) {
        panel = next
        findViewById<View>(R.id.cover_frame).show(next == Panel.COVER)
        queueList.show(next == Panel.QUEUE)
        lyricsList.show(next == Panel.LYRICS)
        look.design.showPanel(sheet, next)
        fillQueue()
        queueList.scrollToPosition(0)
        fillLyrics()
    }

    /** Shows the playing song's words, only while they are open: those in its file at once, then any with times from the internet. */
    private fun fillLyrics() {
        if (panel != Panel.LYRICS || !onScreen) return
        lyricsTicker.removeCallbacks(followSong)
        lyricsTicker.post(followSong)
        val song = currentSong()
        if (song != null && song.id == lyricsOf) return
        lyricsOf = song?.id
        lyricsList.show(Lyrics(emptyList(), false))
        if (song == null) return // The library is still loading, and calls this again.
        fun show(lyrics: Lyrics) = runOnUiThread { if (lyricsOf == song.id) lyricsList.show(lyrics) }
        fun say(title: Int, detail: Int) = runOnUiThread { if (lyricsOf == song.id) lyricsList.say(title, detail) }
        say(R.string.finding_lyrics, R.string.finding_lyrics_detail)
        thread {
            val own = runCatching { openSong(contentResolver, song).use(Id3::read).lyrics?.let(::parseLyrics) }.getOrNull()
            fun showAll(lyrics: Lyrics) {
                show(lyrics)
                val sounding = lyricsFinder.withSounds(song, lyrics)
                if (sounding !== lyrics) show(sounding)
            }
            if (own != null) showAll(own)
            if (own?.timed == true || lyricsOf != song.id) return@thread
            runCatching { lyricsFinder.find(song) }.onSuccess {
                if (it != null && (it.timed || own == null)) showAll(it)
                else if (own == null) say(R.string.no_lyrics, R.string.no_lyrics_detail)
            }.onFailure {
                Log.w("Lyrics", it)
                if (own == null) say(R.string.lyrics_offline, R.string.lyrics_offline_detail)
                runOnUiThread { if (lyricsOf == song.id) lyricsOf = null } // Opening them again tries again.
            }
        }
    }

    /** Runs ten times a second while the words show, so a line lights up when it is sung, also after a seek. */
    private val followSong = object : Runnable {
        override fun run() {
            if (panel != Panel.LYRICS || !onScreen || !sheetOpen) return
            controller?.let { lyricsList.follow(it.currentPosition + 150) } // Early by as long as the light takes to come up.
            lyricsTicker.postDelayed(this, 100)
        }
    }

    private fun fillQueue() {
        if (panel != Panel.QUEUE || !onScreen) return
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
        return if (index == INDEX_UNSET) null else player.getMediaItemAt(index).mediaMetadata
    }

    private fun playFrom(songs: List<Song>, index: Int) {
        controller?.run {
            setMediaItems(songs.map { it.mediaItem }, index, 0)
            prepare()
            play()
        }
        showCurrent()
    }

    private fun playAll(shuffled: Boolean) {
        val songs = shownSongs()
        controller?.shuffleModeEnabled = shuffled
        playFrom(songs, if (shuffled) songs.indices.random() else 0)
    }

    private fun playNext(songs: List<Song>) {
        val player = controller ?: return
        if (player.mediaItemCount == 0) return playFrom(songs, 0)
        player.addMediaItems(player.currentMediaItemIndex + 1, songs.map(Song::queuedItem))
        toast(getString(R.string.playing_next))
    }

    private fun addToQueue(songs: List<Song>) {
        val player = controller ?: return
        if (player.mediaItemCount == 0) return playFrom(songs, 0)
        val spot = queueSpot(player.currentMediaItemIndex, player.mediaItemCount) { player.getMediaItemAt(it).isQueued }
        player.addMediaItems(spot, songs.map(Song::queuedItem))
        toast(getString(R.string.added_to_queue))
    }

    private fun markPlaying(list: ListView, adapter: RowAdapter) {
        val id = currentId()
        list.clearChoices()
        val position = adapter.rows.indexOfFirst { it is Row.OfSong && it.song.id == id }
        if (position >= 0) list.setItemChecked(position + list.headerViewsCount, true)
        adapter.playingId = id
        adapter.setMoving(list, controller?.isPlaying == true)
        adapter.notifyDataSetChanged()
    }

    private fun showCurrent() {
        val current = controller?.currentMediaItem
        markPlaying(list, adapter)

        showMoving()
        fillLyrics()
        if (current == null || typing) return mini.hide()
        mini.show()
        val song = current.mediaMetadata
        miniTitle.text = song.title
        findViewById<TextView>(R.id.sheet_title).text = song.title
        findViewById<TextView>(R.id.sheet_artist).text = song.artist ?: getString(R.string.unknown_artist)
        val isFavourite = current.mediaId in playlists[Playlists.FAVOURITES]
        heart.setImageResource(if (isFavourite) R.drawable.ic_heart else R.drawable.ic_heart_outline)
        heart.contentDescription =
            getString(if (isFavourite) R.string.remove_favourite else R.string.add_favourite)
        val isAdded = playlists.names.any { it != Playlists.FAVOURITES && current.mediaId in playlists[it] }
        addTo.setImageResource(if (isAdded) R.drawable.ic_added else R.drawable.ic_add)
        look.design.showPlaying(sheet, controller?.playWhenReady == true)
        indexBefore = controller?.currentMediaItemIndex ?: INDEX_UNSET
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
        if (slide != 0 && sheetOpen && panel == Panel.COVER && !coverSwiper.isDragging) coverSwiper.slideIn(slide) {
            coverPeek.setImageDrawable(largeCover.drawable)
            show()
        } else show()
        slide = 0
        look.design.showSong(sheet, mini, cover, shownCover)
    }

    // endregion

    private companion object {
        const val COVER_SIZE = 400
        const val PICTURE = 1
        val TILED = listOf(Tab.PLAYLISTS, Tab.ARTISTS, Tab.ALBUMS, Tab.GENRES)
    }
}

fun View.show(visible: Boolean) {
    visibility = if (visible) View.VISIBLE else View.GONE
}
