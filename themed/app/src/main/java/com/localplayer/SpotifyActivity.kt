package com.localplayer

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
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
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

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
        button.show(false)
        action.show(false)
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
    }

    private fun showPlaylists() {
        val found = playlists ?: return loadPlaylists()
        request++
        open = null
        show(
            getString(R.string.spotify_playlists),
            getString(if (found.isEmpty()) R.string.spotify_none else R.string.spotify_choose),
            found.map(Item::OfPlaylist)
        )
        offerLogOut()
        button.offer(R.string.log_in_other_phone) {
            AlertDialog.Builder(this)
                .setTitle(R.string.log_in_other_phone)
                .setMessage(R.string.other_phone_note)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.log_in) { _, _ -> openPage(spotify.loginPage(forOtherPhone = true)) }
                .show()
        }
    }

    /** Makes the other phone's login and hands it to whatever sends files: Bluetooth, mostly. */
    private fun sendLogin(code: String) = network.execute {
        val file = File(cacheDir, "shared/$LOGIN_FILE")
        val made = runCatching {
            file.parentFile!!.mkdirs()
            file.writeText(JSONObject().put("refresh", spotify.loginForOtherPhone(code)).toString())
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
            403, 404 -> getString(if (open == null) R.string.not_added else R.string.not_shared)
            429 -> getString(R.string.too_many)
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

        /** Spindle on the other phone looks for files named like this. */
        const val LOGIN_FILE = "spindle-login.txt"
    }
}
