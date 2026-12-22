package com.localplayer

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors

enum class PlaylistOrder(val label: Int) {
    NAME(R.string.playlist_order_name), NAME_DESCENDING(R.string.playlist_order_name_descending),
    NEWEST(R.string.playlist_order_newest), OLDEST(R.string.playlist_order_oldest),
    MOST_SONGS(R.string.playlist_order_most_songs), FEWEST_SONGS(R.string.playlist_order_fewest_songs);

    val byDate get() = this == NEWEST || this == OLDEST
}

/** [changed] is each playlist's last added song, by id. Unknown dates and counts go last; ties go by name. */
fun sortPlaylists(playlists: List<SpotifyPlaylist>, order: PlaylistOrder, changed: Map<String, String>): List<SpotifyPlaylist> {
    val byName = compareBy(String.CASE_INSENSITIVE_ORDER, SpotifyPlaylist::name)
    val date = { it: SpotifyPlaylist -> changed[it.id]?.ifEmpty { null } }
    val songs = { it: SpotifyPlaylist -> it.songs.takeIf { n -> n >= 0 } }
    return playlists.sortedWith(when (order) {
        PlaylistOrder.NAME -> byName
        PlaylistOrder.NAME_DESCENDING -> compareByDescending(String.CASE_INSENSITIVE_ORDER, SpotifyPlaylist::name) // Not reversed(): Android 5 lacks it.
        PlaylistOrder.NEWEST -> compareBy<SpotifyPlaylist, String?>(nullsLast(reverseOrder()), date).then(byName)
        PlaylistOrder.OLDEST -> compareBy<SpotifyPlaylist, String?>(nullsLast(), date).then(byName)
        PlaylistOrder.MOST_SONGS -> compareBy<SpotifyPlaylist, Int?>(nullsLast(reverseOrder()), songs).then(byName)
        PlaylistOrder.FEWEST_SONGS -> compareBy<SpotifyPlaylist, Int?>(nullsLast(), songs).then(byName)
    })
}

/** Lists the person's Spotify playlists, and finds the songs of one of them on this phone. */
class SpotifyActivity : Activity() {
    private sealed interface Item {
        class Heading(val text: String) : Item
        class OfPlaylist(val playlist: SpotifyPlaylist) : Item
        class OfMatch(val match: Match) : Item
    }

    private val spotify by lazy { Spotify(getSharedPreferences("spotify", MODE_PRIVATE)) }
    private val network = Executors.newSingleThreadExecutor()
    private val title by lazy { findViewById<TextView>(R.id.spotify_title) }
    private val action by lazy { findViewById<Button>(R.id.spotify_action) }
    private val message by lazy { findViewById<TextView>(R.id.spotify_message) }
    private val button by lazy { findViewById<Button>(R.id.spotify_button) }
    private val list by lazy { findViewById<ListView>(R.id.spotify_list) }
    private val search by lazy { findViewById<EditText>(R.id.spotify_search) }
    private val sort by lazy { findViewById<Button>(R.id.spotify_sort) }
    private val tools by lazy { findViewById<View>(R.id.spotify_tools) }
    private val count by lazy { findViewById<TextView>(R.id.spotify_count) }
    private val other by lazy { findViewById<Button>(R.id.spotify_other) }
    private val settings by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private var order
        get() = PlaylistOrder.entries.find { it.name == settings.getString(ORDER, null) } ?: PlaylistOrder.NAME
        set(value) = settings.edit().putString(ORDER, value.name).apply()

    /** Each playlist's last added song, by id, once a date order needed them. */
    private val changed = HashMap<String, String>()
    private var playlists: List<SpotifyPlaylist>? = null
    private var open: SpotifyPlaylist? = null

    /** The playlist on this phone to bring up to date, if that is why this screen is open. */
    private var syncing: String? = null
    private var matches = emptyList<Match>()

    /** The uncertain ones the person says are the same. */
    private val confirmed = mutableSetOf<Match>()

    /** Goes up with each request, so an answer nobody waits for any more is dropped. */
    private var request = 0

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        applyOverrideConfiguration(Look.saved(base).configuration())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.spotify)
        findViewById<View>(R.id.spotify_back).setOnClickListener { goBack() }
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ -> choose(adapter.items[position]) }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable) {
                if (open == null && playlists != null) fillPlaylists()
            }
        })
        start(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        start(intent)
    }

    override fun onDestroy() {
        // Sending is done by now; the login should not lie around.
        if (isFinishing) File(cacheDir, "shared/$LOGIN_FILE").delete()
        network.shutdown()
        super.onDestroy()
    }

    @Deprecated("Still called because the manifest opts out of predictive back")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() = goBack()

    private fun goBack() {
        if (open == null || syncing != null) finish() else showPlaylists()
    }

    private fun start(intent: Intent) {
        intent.data?.takeIf(spotify::expectsOtherPhone)?.let { link ->
            val code = link.getQueryParameter("code")
            if (code != null) sendLogin(code)
            else Toast.makeText(this, getString(R.string.login_stopped, link.getQueryParameter("error")), Toast.LENGTH_LONG).show()
        }
        val link = intent.data?.takeIf(spotify::expects)
        val code = link?.getQueryParameter("code")
        if (intent.data == null) syncing = intent.getStringExtra(SYNC) // Coming back from the login keeps it.
        val name = syncing
        val source = name?.let(Playlists(this)::source)
        when {
            source != null && (code != null || link == null && spotify.loggedIn) ->
                loadMatches(SpotifyPlaylist(source.id, name, "", -1)) { code?.let(::finishLogin) }
            code != null -> loadPlaylists { finishLogin(code) }
            link != null -> showLogin(getString(R.string.login_stopped, link.getQueryParameter("error")))
            spotify.loggedIn -> loadPlaylists()
            else -> showLogin(getString(R.string.spotify_welcome))
        }
    }

    private fun finishLogin(code: String) {
        spotify.finishLogin(code)
        PhotoJob.start(this)
    }

    // region Screens

    private fun show(heading: String, text: String, items: List<Item> = emptyList()) {
        title.text = heading
        message.text = text
        message.show(text.isNotEmpty())
        button.show(false)
        action.show(false)
        search.show(false)
        tools.show(false)
        other.show(false)
        adapter.items = items
        adapter.notifyDataSetChanged()
        list.setSelection(0)
    }

    private fun Button.offer(label: Int, then: () -> Unit) {
        setText(label)
        setOnClickListener { then() }
        show(true)
    }

    private fun showLogin(text: String) {
        open = null
        playlists = null
        show(getString(R.string.spotify_playlists), text)
        button.offer(R.string.log_in) { openPage(spotify.loginPage()) }
        action.offer(if (spotify.ownApp.isEmpty()) R.string.use_own_app else R.string.change_spotify_app) { setUp() }
    }

    /** For people who would rather not share this app's Spotify limits: their own app's Client ID. */
    private fun setUp() {
        val form = layoutInflater.inflate(R.layout.spotify_setup, null)
        val client = form.findViewById<EditText>(R.id.setup_client).apply { setText(spotify.ownApp) }
        form.findViewById<TextView>(R.id.setup_redirect).text = Spotify.REDIRECT
        form.findViewById<View>(R.id.setup_copy).setOnClickListener {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(Spotify.REDIRECT, Spotify.REDIRECT))
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
        }
        val video = getString(R.string.setup_video_url)
        form.findViewById<View>(R.id.setup_video).run {
            show(video.isNotEmpty())
            setOnClickListener { openPage(Uri.parse(video)) }
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.use_own_app)
            .setView(form)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.save_app, null) // Set below, so a mistake keeps the dialog open.
            .apply { if (spotify.ownApp.isNotEmpty()) setNeutralButton(R.string.forget_app) { _, _ -> saveApp("") } }
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val id = client.text.toString().trim().lowercase()
            if (!Spotify.looksLikeKey(id)) {
                client.error = getString(R.string.setup_bad_client)
                return@setOnClickListener
            }
            saveApp(id)
            dialog.dismiss()
        }
    }

    private fun saveApp(id: String) {
        request++
        if (id != spotify.ownApp) ArtistPhotos.forget(this)
        spotify.setApp(id)
        showLogin(getString(R.string.spotify_welcome))
    }

    private fun showPlaylists() {
        val found = playlists ?: return loadPlaylists()
        if (order.byDate && found.any { it.id !in changed }) return loadDates(found)
        request++
        open = null
        show(getString(R.string.spotify_playlists), "")
        fillPlaylists()
        search.show(found.isNotEmpty())
        tools.show(found.isNotEmpty())
        sort.setOnClickListener { chooseOrder() }
        sort.text = getString(R.string.sorted_by, getString(order.label))
        offerLogOut()
        other.offer(R.string.log_in_other_phone) {
            AlertDialog.Builder(this)
                .setTitle(R.string.log_in_other_phone)
                .setMessage(R.string.other_phone_note)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.log_in) { _, _ -> openPage(spotify.loginPage(forOtherPhone = true)) }
                .show()
        }
    }

    /** Only the list and its message, so typing in the search keeps its place. */
    private fun fillPlaylists() {
        val found = playlists ?: return
        val query = search.text.toString().trim()
        val shown = sortPlaylists(found.filter { it.name.contains(query, ignoreCase = true) }, order, changed)
        message.text = when {
            found.isEmpty() -> getString(R.string.spotify_none)
            shown.isEmpty() -> getString(R.string.no_playlists_match)
            else -> ""
        }
        message.show(message.text.isNotEmpty())
        count.text = resources.getQuantityString(R.plurals.playlist_count, shown.size, shown.size)
        adapter.items = shown.map(Item::OfPlaylist)
        adapter.notifyDataSetChanged()
        list.setSelection(0)
    }

    private fun chooseOrder() {
        AlertDialog.Builder(this)
            .setTitle(R.string.sort_playlists_by)
            .setSingleChoiceItems(PlaylistOrder.entries.map { getString(it.label) }.toTypedArray(), order.ordinal) { dialog, which ->
                dialog.dismiss()
                order = PlaylistOrder.entries[which]
                showPlaylists()
            }
            .show()
    }

    /** One request for each hundred songs, four playlists at a time; only changed playlists ask again. */
    private fun loadDates(found: List<SpotifyPlaylist>) {
        load(getString(R.string.spotify_playlists), retry = { loadDates(found) }, work = {
            val pool = Executors.newFixedThreadPool(4)
            try {
                found.filter { it.id !in changed }.map { pool.submit<Pair<String, String>> { it.id to spotify.lastAdded(it) } }
                    .associate { it.get() }
            } catch (e: ExecutionException) {
                throw e.cause ?: e
            } finally {
                pool.shutdownNow()
            }
        }) {
            changed += it
            showPlaylists()
        }
    }

    /** Makes the other phone's login and hands it to whatever sends files: Bluetooth, mostly. */
    private fun sendLogin(code: String) = network.execute {
        val file = File(cacheDir, "shared/$LOGIN_FILE")
        val made = runCatching {
            file.parentFile!!.mkdirs()
            val login = JSONObject().put("refresh", spotify.loginForOtherPhone(code))
            // A login only works with the Spotify app it was made with, so the old phone needs its Client ID too.
            if (spotify.ownApp.isNotEmpty()) login.put("client", spotify.ownApp)
            file.writeText(login.toString())
        }
        runOnUiThread {
            made.onFailure {
                Log.w("SpotifyActivity", it)
                return@runOnUiThread Toast.makeText(this, getString(R.string.login_not_made, it.message), Toast.LENGTH_LONG).show()
            }
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(this, "$packageName.files", file))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(send, getString(R.string.send_login)))
        }
    }

    private fun offerLogOut() = action.offer(R.string.log_out) {
        request++
        spotify.logOut()
        ArtistPhotos.forget(this)
        showLogin(getString(R.string.spotify_welcome))
    }

    private fun showMatches(playlist: SpotifyPlaylist) {
        val (sure, others) = matches.partition { it.sure }
        val (maybe, missing) = others.partition { it.song != null }
        fun section(label: Int, of: List<Match>) =
            if (of.isEmpty()) emptyList() else listOf(Item.Heading(getString(label, of.size))) + of.map(Item::OfMatch)
        show(
            playlist.name, "",
            section(R.string.check_these, maybe) + section(R.string.missing_songs, missing) + section(R.string.found_songs, sure)
        )
        showCount()
    }

    private fun showCount() {
        val found = found()
        message.text = getString(R.string.found_of, matches.count { it.sure || it in confirmed }, matches.size)
        message.show(true)
        if (found.isEmpty()) action.show(false) else action.offer(R.string.save) { save() }
    }

    // endregion
    // region Loading

    private fun loadPlaylists(first: () -> Unit = {}) {
        open = null
        load(getString(R.string.spotify_playlists), retry = { loadPlaylists() }, work = {
            first()
            spotify.playlists()
        }) {
            playlists = it
            showPlaylists()
        }
    }

    private fun loadMatches(playlist: SpotifyPlaylist, first: () -> Unit = {}) {
        open = playlist
        load(playlist.name, retry = { loadMatches(playlist) }, work = {
            first()
            val tracks = spotify.tracks(playlist)
            val matcher = Matcher(loadSongs(contentResolver))
            tracks.map(matcher::find)
        }) {
            matches = it
            confirmed.clear()
            val saved = Playlists(this)
            val name = playlist.name.trim()
            val source = saved.source(name)?.takeIf { it.id == playlist.id }
            val before = if (source == null) emptyList() else saved[name]
            confirmed += unsure().filter { it.song!!.id in before }
            if (syncing == null || source == null || !sync(saved, name, before, source)) showMatches(playlist)
        }
    }

    /** False if the person has to look: nothing was found, or there are songs they were not asked about before. */
    private fun sync(saved: Playlists, name: String, before: List<String>, source: Source): Boolean {
        val now = found()
        if (now.isEmpty()) return false
        saved.set(name, now, source)
        val added = (now - before.toSet()).size
        val removed = (before - now.toSet()).size
        val text = if (added + removed == 0) getString(R.string.up_to_date, name) else getString(R.string.synced, name, added, removed)
        Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()
        if (unsure().any { it !in confirmed && it.song!!.id !in source.refused }) return false
        finish()
        return true
    }

    private fun <T> load(heading: String, retry: () -> Unit, work: () -> T, done: (T) -> Unit) {
        show(heading, getString(R.string.loading))
        val mine = ++request
        network.execute {
            val result = runCatching(work)
            runOnUiThread {
                if (isDestroyed || mine != request) return@runOnUiThread
                result.onSuccess(done).onFailure { problem ->
                    Log.w("SpotifyActivity", problem)
                    if (!spotify.loggedIn) return@onFailure showLogin(explain(problem))
                    message.text = explain(problem)
                    button.offer(R.string.try_again, retry)
                    if (open == null) offerLogOut()
                }
            }
        }
    }

    private fun explain(problem: Throwable) = when (problem) {
        is LoggedOut -> getString(R.string.log_in_again)
        is HttpError -> when (problem.code) {
            403, 404 -> getString(when {
                open != null -> R.string.not_shared
                spotify.ownApp.isEmpty() -> R.string.not_added
                else -> R.string.not_added_own
            })
            429 -> spotify.pausedUntil.takeIf { it > System.currentTimeMillis() }
                ?.let { getString(R.string.too_many_until, android.text.format.DateFormat.getTimeFormat(this).format(it)) }
                ?: getString(R.string.too_many)
            else -> getString(R.string.spotify_error, problem.code)
        }
        is JSONException -> getString(R.string.odd_answer)
        is IOException -> getString(R.string.offline)
        else -> throw problem
    }

    // endregion

    private fun choose(item: Item) {
        when (item) {
            is Item.Heading -> Unit
            is Item.OfPlaylist -> loadMatches(item.playlist)
            is Item.OfMatch -> {
                val match = item.match
                if (match.sure || match.song == null) return match.track.link?.let { openPage(Uri.parse(it)) } ?: Unit
                if (!confirmed.remove(match)) confirmed += match
                adapter.notifyDataSetChanged()
                showCount()
            }
        }
    }

    private fun openPage(page: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, page))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_browser, Toast.LENGTH_LONG).show()
        }
    }

    private fun unsure() = matches.filter { !it.sure && it.song != null }

    /** In Spotify's order. */
    private fun found() = matches.filter { it.sure || it in confirmed }.mapNotNull { it.song?.id }.distinct()

    private fun save() {
        val name = open?.name?.trim().orEmpty()
        val saved = Playlists(this)
        fun write() {
            val refused = unsure().filter { it !in confirmed }.map { it.song!!.id }
            saved.set(name, found(), Source(open!!.id, refused))
            Toast.makeText(applicationContext, getString(R.string.playlist_saved, name), Toast.LENGTH_LONG).show()
            finish()
        }
        if (name !in saved || saved.source(name)?.id == open?.id) return write()
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.replace_playlist, name))
            .setMessage(R.string.replace_playlist_note)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.replace) { _, _ -> write() }
            .show()
    }

    private val adapter = object : BaseAdapter() {
        var items = emptyList<Item>()

        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (items[position] is Item.Heading) 0 else 1
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = items[position] !is Item.Heading

        override fun getView(position: Int, old: View?, parent: ViewGroup): View {
            val item = items[position]
            val view = old ?: layoutInflater.inflate(
                if (item is Item.Heading) R.layout.spotify_heading else R.layout.spotify_row, parent, false
            )
            when (item) {
                is Item.Heading -> (view as TextView).text = item.text
                is Item.OfPlaylist -> item.playlist.run {
                    val count = if (songs < 0) null else resources.getQuantityString(R.plurals.song_count, songs, songs)
                    fillRow(view, name, listOfNotNull(count, owner.ifEmpty { null }).joinToString(" • "), null)
                }
                is Item.OfMatch -> item.match.run {
                    val artists = track.artists.joinToString(", ")
                    if (sure || song == null) fillRow(view, track.title, artists, null)
                    else fillRow(
                        view, track.title,
                        getString(R.string.on_spotify, "$artists • ${formatDuration(track.durationMs)}") + "\n" +
                            getString(R.string.on_phone, listOfNotNull(song.title, song.artist, formatDuration(song.durationMs)).joinToString(" • ")),
                        this in confirmed
                    )
                }
            }
            return view
        }
    }

    private fun fillRow(view: View, title: String, subtitle: String, ticked: Boolean?) {
        view.findViewById<TextView>(R.id.title).text = title
        view.findViewById<TextView>(R.id.subtitle).text = subtitle
        view.findViewById<CheckBox>(R.id.same).run {
            show(ticked != null)
            isChecked = ticked == true
        }
    }

    companion object {
        /** Opens this screen to bring the playlist with this name up to date. */
        const val SYNC = "sync"

        private const val ORDER = "spotify_order"

        /** Spindle on the other phone looks for files named like this. */
        const val LOGIN_FILE = "spindle-login.txt"
    }
}
