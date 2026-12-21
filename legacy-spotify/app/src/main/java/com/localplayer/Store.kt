package com.localplayer

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** The Spotify playlist a playlist was made from, and the phone's songs that were said not to be on it. */
class Source(val id: String, val refused: List<String>)

/** How a playlist shows its songs. They are kept in the order they were added. */
enum class SongOrder(val label: Int) { // Saved by name, so this order is only the list's.
    NAME(R.string.order_name),
    NEWEST(R.string.order_newest),
    OLDEST(R.string.order_oldest),
    CUSTOM(R.string.order_custom)
}

/**
 * The custom order: the songs in [custom] that are still in the playlist, then any added since, by
 * when they were added.
 */
fun arrange(added: List<String>, custom: List<String>): List<String> {
    val members = added.toSet()
    val placed = custom.filter { it in members }
    return placed + (added - placed.toSet())
}

/** Playlists by name, holding song ids. Songs missing from the phone stay listed in case the SD card returns. */
class Playlists(context: Context) {
    private val prefs = context.getSharedPreferences("playlists", Context.MODE_PRIVATE)
    private val all = sortedMapOf<String, List<String>>(String.CASE_INSENSITIVE_ORDER).apply {
        put(FAVOURITES, emptyList())
        val saved = JSONObject(prefs.getString("all", "{}")!!)
        for (name in saved.keys()) put(name, saved.getJSONArray(name).toStrings())
    }
    private val sources = sortedMapOf<String, Source>(String.CASE_INSENSITIVE_ORDER).apply {
        val saved = JSONObject(prefs.getString("sources", "{}")!!)
        for (name in saved.keys()) saved.getJSONObject(name).let {
            put(name, Source(it.getString("id"), it.getJSONArray("refused").toStrings()))
        }
    }

    private val pictures = File(context.filesDir, "covers")

    private val orders = sortedMapOf<String, SongOrder>(String.CASE_INSENSITIVE_ORDER).apply {
        val saved = JSONObject(prefs.getString("orders", "{}")!!)
        for (name in saved.keys()) SongOrder.entries.find { it.name == saved.getString(name) }?.let { put(name, it) }
    }

    /** Only for playlists ever put in their own order. */
    private val custom = sortedMapOf<String, List<String>>(String.CASE_INSENSITIVE_ORDER).apply {
        val saved = JSONObject(prefs.getString("custom", "{}")!!)
        for (name in saved.keys()) put(name, saved.getJSONArray(name).toStrings())
    }

    /** The name of a design, or of a file in [pictures]. */
    private val looks = sortedMapOf<String, String>(String.CASE_INSENSITIVE_ORDER).apply {
        val saved = JSONObject(prefs.getString("designs", "{}")!!)
        for (name in saved.keys()) put(name, saved.getString(name))
    }

    /** Favourites sorts first because its name is empty. */
    val names get() = all.keys.toList()

    operator fun get(name: String) = all[name].orEmpty()

    operator fun contains(name: String) = name in all

    fun create(name: String) = save { put(name, emptyList()) }

    /** The person's own picture, if they chose one. */
    /** Favourites has its own cover, which nobody changes. */
    fun picture(name: String): Uri? = if (name == FAVOURITES) null else looks[name]?.let { File(pictures, it) }?.takeIf(File::isFile)?.let(Uri::fromFile)

    fun design(name: String) =
        if (name == FAVOURITES) PlaylistDesign.usual(name) else PlaylistDesign.entries.find { it.name == looks[name] } ?: PlaylistDesign.usual(name)

    fun setDesign(name: String, design: PlaylistDesign) = setLook(name, design.name)

    fun setPicture(name: String, jpeg: ByteArray) {
        val file = "${UUID.randomUUID()}.jpg" // A new name each time, so no old copy is shown.
        pictures.mkdirs()
        File(pictures, file).writeBytes(jpeg)
        setLook(name, file)
    }

    private fun setLook(name: String, look: String?) {
        val old = if (look == null) looks.remove(name) else looks.put(name, look)
        save {}
        if (old != null) File(pictures, old).delete() // Does nothing for a design.
    }

    /** With [id] or without it. */
    fun mark(name: String, id: String, within: Boolean) {
        if (within != id in this[name]) if (within) add(name, id) else remove(name, id)
    }

    /** Null if the playlist was made on this phone. */
    fun source(name: String) = sources[name]

    /** Makes the playlist, or replaces what is in it. */
    fun set(name: String, songs: List<String>, source: Source) {
        sources[name] = source
        save { put(name, songs) }
    }

    fun order(name: String) = orders[name] ?: SongOrder.OLDEST

    fun setOrder(name: String, order: SongOrder) {
        orders[name] = order
        save {}
    }

    /** In the custom order, for that choice. */
    fun arranged(name: String) = arrange(this[name], custom[name].orEmpty())

    /** Puts the playlist in this order, from Edit order. */
    fun arrange(name: String, songs: List<String>) {
        custom[name] = songs
        orders[name] = SongOrder.CUSTOM
        save {}
    }

    /** Moves the song to [place] in the custom order. */
    fun move(name: String, song: String, place: Int) {
        val songs = arranged(name).toMutableList()
        songs.remove(song)
        songs.add(place.coerceIn(0, songs.size), song)
        custom[name] = songs
        save {}
    }

    fun delete(name: String) {
        orders.remove(name)
        custom.remove(name)
        sources.remove(name)
        save { remove(name) }
        setLook(name, null)
    }

    fun rename(from: String, to: String) {
        val look = looks.remove(from) ?: PlaylistDesign.usual(from).name
        looks[to] = look
        orders.remove(from)?.let { orders[to] = it }
        custom.remove(from)?.let { custom[to] = it }
        sources.remove(from)?.let { sources[to] = it }
        save { remove(from)?.let { put(to, it) } }
    }

    fun add(name: String, song: String) = save { put(name, this[name].orEmpty() - song + song) }

    fun remove(name: String, song: String) = save { put(name, this[name].orEmpty() - song) }

    private fun save(change: MutableMap<String, List<String>>.() -> Unit) {
        all.change()
        val json = JSONObject()
        for ((name, songs) in all) json.put(name, JSONArray(songs))
        val links = JSONObject()
        for ((name, source) in sources) {
            links.put(name, JSONObject().put("id", source.id).put("refused", JSONArray(source.refused)))
        }
        val covers = JSONObject()
        for ((name, look) in looks) covers.put(name, look)
        val sorted = JSONObject()
        for ((name, order) in orders) sorted.put(name, order.name)
        val arranged = JSONObject()
        for ((name, songs) in custom) arranged.put(name, JSONArray(songs))
        prefs.edit().putString("all", json.toString()).putString("sources", links.toString())
            .putString("designs", covers.toString())
            .putString("orders", sorted.toString())
            .putString("custom", arranged.toString()).apply()
    }

    companion object {
        const val FAVOURITES = ""
    }
}

/** What was playing, so it can come back after the app closes. The long queue gets its own file. */
class SavedQueue(context: Context) {
    val state = context.getSharedPreferences("state", Context.MODE_PRIVATE)!!
    private val queue = context.getSharedPreferences("queue", Context.MODE_PRIVATE)

    /** The shuffled play order, as positions in [songs]. */
    var order: List<Int>
        get() = JSONArray(queue.getString("order", "[]")).let { saved -> List(saved.length(), saved::getInt) }
        set(value) = queue.edit().putString("order", JSONArray(value).toString()).apply()

    var songs: List<String>
        get() = JSONArray(queue.getString("songs", "[]")).toStrings()
        set(value) = queue.edit().putString("songs", JSONArray(value).toString()).apply()
}

private fun JSONArray.toStrings() = List(length(), ::getString)
