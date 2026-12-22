package com.localplayer

import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.net.ssl.HttpsURLConnection

/** [songs] is -1 if Spotify does not say. [snapshot] changes whenever the playlist does. */
class SpotifyPlaylist(val id: String, val name: String, val owner: String, val songs: Int, val snapshot: String = "")

/** An artist's page on Spotify, and where their photo is in two sizes. */
class ArtistPage(val link: String, val small: String, val large: String)

/** One of the artists a search found. [followers] is 0 if Spotify does not say. */
class ArtistChoice(val name: String, val followers: Int, val page: ArtistPage)

fun download(url: String, agent: String? = null): ByteArray {
    val link = URL(url).openConnection() as HttpsURLConnection
    if (agent != null) link.setRequestProperty("User-Agent", agent) // Android's own names the phone.
    link.connectTimeout = 15_000
    link.readTimeout = 15_000
    val code = link.responseCode
    if (code != 200) throw HttpError(code, url, link.getHeaderField("Retry-After")?.toLongOrNull() ?: 60)
    return link.inputStream.use { it.readBytes() }
}

/** The saved login no longer works, so the person has to log in again. */
class LoggedOut : IOException("Please log in again.")

/** [waitSeconds] is how long Spotify wants to be left alone, after too many requests. */
class HttpError(val code: Int, val body: String, val waitSeconds: Long = 60) : IOException("Answered with error $code: $body")

/** Seconds to leave Spotify alone after its [strikes]th "too many" in a row: doubles each time, at most a day. */
fun pauseFor(retryAfter: Long, strikes: Int) = maxOf(retryAfter, 60L shl (strikes - 1).coerceIn(0, 11)).coerceAtMost(24 * 60 * 60)

fun form(vararg fields: Pair<String, String>) =
    fields.joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, "UTF-8")}" }

/** Logs in without a client secret (PKCE) and reads playlists. Everything but [loginPage] and [logOut] uses the network. */
class Spotify(private val saved: SharedPreferences) {
    private var access: String? = null

    val loggedIn get() = saved.contains(REFRESH)

    /** The person's own Spotify app, made in Spotify's dashboard, if they set one up; else this app's. */
    val ownApp get() = saved.getString(CLIENT, null).orEmpty()

    private val clientId get() = ownApp.ifEmpty { CLIENT_ID }

    /** A new app logs out: a login belongs to the app it was made with. Empty goes back to this app's. */
    fun setApp(clientId: String) {
        if (clientId != ownApp) logOut()
        saved.edit().putString(CLIENT, clientId).apply()
    }

    /** Until when Spotify told us to leave it alone. */
    val pausedUntil get() = saved.getLong(PAUSED, 0)

    /**
     * Saved, not just remembered: Android may close the app while the browser is open.
     * [forOtherPhone] starts a login of its own for a phone too old to log in, see [loginForOtherPhone].
     */
    fun loginPage(forOtherPhone: Boolean = false): Uri {
        val verifier = random()
        val state = random()
        val key = if (forOtherPhone) OTHER else ""
        saved.edit().putString(key + VERIFIER, verifier).putString(key + STATE, state).apply()
        val hash = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())
        return Uri.parse("https://accounts.spotify.com/authorize?" + form(
            "client_id" to clientId,
            "response_type" to "code",
            "redirect_uri" to REDIRECT,
            "state" to state,
            "scope" to "playlist-read-private playlist-read-collaborative",
            "code_challenge_method" to "S256",
            "code_challenge" to Base64.encodeToString(hash, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP),
        ))
    }

    /** True when [link] answers the login we started; any other app can open our link too. */
    fun expects(link: Uri) = saved.getString(STATE, null)?.let { it == link.getQueryParameter("state") } ?: false

    fun expectsOtherPhone(link: Uri) =
        saved.getString(OTHER + STATE, null)?.let { it == link.getQueryParameter("state") } ?: false

    /**
     * The other phone's login, not kept here. It is a login of its own: sharing this phone's would
     * log one of them out whenever Spotify swaps the key.
     */
    fun loginForOtherPhone(code: String): String {
        val verifier = saved.getString(OTHER + VERIFIER, null) ?: throw LoggedOut()
        saved.edit().remove(OTHER + VERIFIER).remove(OTHER + STATE).apply()
        return token("grant_type" to "authorization_code", "code" to code,
            "redirect_uri" to REDIRECT, "code_verifier" to verifier).getString("refresh_token")
    }

    fun finishLogin(code: String) {
        val verifier = saved.getString(VERIFIER, null) ?: throw LoggedOut()
        saved.edit().remove(VERIFIER).remove(STATE).apply()
        keep(token("grant_type" to "authorization_code", "code" to code,
            "redirect_uri" to REDIRECT, "code_verifier" to verifier))
    }

    /** Keeps the person's own Spotify app, so they can log in again without setting it up. */
    fun logOut() {
        val app = ownApp
        access = null
        saved.edit().clear().putString(CLIENT, app).apply()
    }

    fun playlists() = all("me/playlists", 50).map {
        SpotifyPlaylist(
            it.getString("id"),
            it.optString("name"),
            it.optJSONObject("owner")?.optString("display_name").orEmpty(),
            it.optJSONObject("items")?.optInt("total", -1) ?: -1,
            it.optString("snapshot_id"),
        )
    }.filter { it.name.isNotEmpty() }

    /**
     * When a song was last added, as Spotify writes it ("2024-05-01T10:00:00Z", so it sorts as text).
     * Spotify keeps no date for the playlist itself. Empty if no song has one.
     */
    fun lastAdded(playlist: SpotifyPlaylist): String {
        // Kept until the playlist changes, so the date orders need no requests next time.
        val kept = saved.getString(DATE + playlist.id, null)?.split(' ')
        if (playlist.snapshot.isNotEmpty() && kept?.size == 2 && kept[0] == playlist.snapshot) return kept[1]
        return all("playlists/${playlist.id}/items?fields=items(added_at),next", 100)
            .mapNotNull { if (it.isNull("added_at")) null else it.optString("added_at") }.maxOrNull().orEmpty()
            .also { saved.edit().putString(DATE + playlist.id, "${playlist.snapshot} $it").apply() }
    }

    /** Without podcasts, and without songs Spotify has removed. */
    fun tracks(playlist: SpotifyPlaylist) = all("playlists/${playlist.id}/items", 100).mapNotNull { entry ->
        val item = entry.optJSONObject("item") ?: return@mapNotNull null
        val artists = item.optJSONArray("artists") ?: return@mapNotNull null
        val name = item.optString("name").ifBlank { return@mapNotNull null } // A removed song can stay as an entry without a name.
        Track(
            name,
            List(artists.length()) { artists.getJSONObject(it).optString("name") },
            item.optLong("duration_ms"),
            item.optJSONObject("external_urls")?.optString("spotify")?.ifEmpty { null },
        )
    }

    /** Null if nobody there has exactly this name and a photo: Spotify then offers others. */
    // Many share a name (half of a test library did): the best known one with a photo is the likely one.
    fun artist(name: String) = artists(name).firstOrNull { sameName(it.name, name) }?.page

    /** Everyone a search for [query] finds who has a photo, best known first. */
    fun artists(query: String): List<ArtistChoice> {
        val url = "https://api.spotify.com/v1/search?" + form("type" to "artist", "limit" to "10", "q" to query)
        val found = get(url).getJSONObject("artists").getJSONArray("items")
        return (0 until found.length()).mapNotNull(found::optJSONObject)
            .filter { (it.optJSONArray("images")?.length() ?: 0) > 0 }
            .sortedByDescending { it.optInt("popularity") }
            .map { artist ->
                val images = artist.getJSONArray("images")
                // They come widest first.
                fun atLeast(width: Int) = (0 until images.length()).map(images::getJSONObject)
                    .let { all -> all.lastOrNull { it.optInt("width") >= width } ?: all[0] }.getString("url")
                ArtistChoice(
                    artist.optString("name"), artist.optJSONObject("followers")?.optInt("total") ?: 0,
                    ArtistPage(artist.getJSONObject("external_urls").getString("spotify"), atLeast(300), atLeast(600)),
                )
            }
    }

    private fun all(what: String, limit: Int): List<JSONObject> {
        val found = mutableListOf<JSONObject>()
        var offset = 0
        do {
            val page = get("https://api.spotify.com/v1/$what${if ('?' in what) '&' else '?'}limit=$limit&offset=$offset")
            val items = page.getJSONArray("items")
            for (i in 0 until items.length()) items.optJSONObject(i)?.let(found::add)
            offset += items.length()
        } while (items.length() > 0 && !page.isNull("next"))
        return found
    }

    private fun get(url: String): JSONObject {
        val token = access ?: refresh()
        return try {
            send(url, "Bearer $token")
        } catch (e: HttpError) {
            if (e.code != 401) throw e
            send(url, "Bearer ${refresh()}")
        }
    }

    /** One at a time: two screens using the same old token would log the person out. */
    private fun refresh(): String = synchronized(Spotify::class.java) {
        val old = saved.getString(REFRESH, null) ?: throw LoggedOut()
        try {
            keep(token("grant_type" to "refresh_token", "refresh_token" to old))
        } catch (e: HttpError) {
            if ("invalid_grant" !in e.body) throw e
            logOut()
            throw LoggedOut()
        }
    }

    private fun keep(answer: JSONObject): String {
        // Spotify only sometimes sends a new refresh token; then the old one stops working.
        answer.optString("refresh_token").takeIf { it.isNotEmpty() }
            ?.let { saved.edit().putString(REFRESH, it).apply() }
        return answer.getString("access_token").also { access = it }
    }

    private fun token(vararg fields: Pair<String, String>) =
        send("https://accounts.spotify.com/api/token", null, form("client_id" to clientId, *fields))

    /** [auth] is the whole Authorization header, if any. */
    private fun send(url: String, auth: String?, body: String? = null): JSONObject {
        val now = System.currentTimeMillis()
        val until = saved.getLong(PAUSED, 0)
        if (now < until) throw HttpError(429, "Paused", (until - now) / 1000 + 1) // Asking while told off only prolongs it.
        val link = URL(url).openConnection() as HttpURLConnection
        try {
            link.connectTimeout = 15_000
            link.readTimeout = 15_000
            auth?.let { link.setRequestProperty("Authorization", it) }
            if (body != null) {
                link.doOutput = true
                link.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = link.responseCode
            val text = (if (code < 400) link.inputStream else link.errorStream)
                ?.use { it.bufferedReader().readText() }.orEmpty()
            val retryAfter = link.getHeaderField("Retry-After")?.toLongOrNull() ?: 60
            if (code == 429) {
                val strikes = saved.getInt(STRIKES, 0) + 1
                val wait = pauseFor(retryAfter, strikes)
                Log.w("Spotify", "Too many requests: asked to wait ${retryAfter}s, pausing ${wait}s. $text")
                saved.edit().putLong(PAUSED, now + wait * 1000).putInt(STRIKES, strikes).apply()
                throw HttpError(code, text, wait)
            }
            if (code != 200) throw HttpError(code, text, retryAfter)
            if (saved.contains(STRIKES)) saved.edit().remove(STRIKES).apply()
            return JSONObject(text)
        } finally {
            link.disconnect()
        }
    }

    private fun random() = ByteArray(32).also { SecureRandom().nextBytes(it) }
        .joinToString("") { "%02x".format(it) }

    companion object {
        /** People paste this into their own Spotify app's settings too. */
        const val REDIRECT = "localplayer-spotify://callback"

        /** What Spotify's dashboard shows: 32 letters and digits. */
        fun looksLikeKey(text: String) = text.matches(Regex("[0-9a-f]{32}"))

        /** Public by design; there is no secret in this app. */
        private const val CLIENT_ID = "2ac80be23d8c451684da0485d2572bb8"
        private const val CLIENT = "client_id"
        private const val REFRESH = "refresh"
        private const val VERIFIER = "verifier"
        private const val STATE = "state"
        private const val OTHER = "other_"
        private const val PAUSED = "paused_until"
        private const val STRIKES = "strikes"
        private const val DATE = "date_"
    }
}
