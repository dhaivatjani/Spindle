package com.localplayer

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Playlists by name, holding song ids. Songs missing from the phone stay listed in case the SD card returns. */
class Playlists(context: Context) {
    private val prefs = context.getSharedPreferences("playlists", Context.MODE_PRIVATE)
    private val all = sortedMapOf<String, List<String>>(String.CASE_INSENSITIVE_ORDER).apply {
        put(FAVOURITES, emptyList())
        val saved = JSONObject(prefs.getString("all", "{}")!!)
        for (name in saved.keys()) put(name, saved.getJSONArray(name).toStrings())
    }

    /** Favourites sorts first because its name is empty. */
    val names get() = all.keys.toList()

    operator fun get(name: String) = all[name].orEmpty()

    operator fun contains(name: String) = name in all

    fun create(name: String) = save { put(name, emptyList()) }

    fun delete(name: String) = save { remove(name) }

    fun rename(from: String, to: String) = save { remove(from)?.let { put(to, it) } }

    fun add(name: String, song: String) = save { put(name, this[name].orEmpty() - song + song) }

    fun remove(name: String, song: String) = save { put(name, this[name].orEmpty() - song) }

    private fun save(change: MutableMap<String, List<String>>.() -> Unit) {
        all.change()
        val json = JSONObject()
        for ((name, songs) in all) json.put(name, JSONArray(songs))
        prefs.edit().putString("all", json.toString()).apply()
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
