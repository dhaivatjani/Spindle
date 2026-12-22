package com.localplayer

import android.content.Context
import android.util.Log
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.abs

/** One line of a song's words, sung from [at] milliseconds on. [sound] is how to say it, in English letters. */
data class LyricLine(val at: Long, val text: String, val sound: String? = null)

/** Without times ([timed] is false) every line's time is 0. */
data class Lyrics(val lines: List<LyricLine>, val timed: Boolean) {
    /** The line being sung at [position], or -1 before the first. */
    fun lineAt(position: Long) = lines.indexOfLast { it.at <= position }
}

/** Shown while nobody sings. Not a note sign: old Samsungs draw that in dark grey. */
const val PAUSE = "•  •  •"

private const val TIME = "\\[(\\d+):(\\d\\d)(?:[.:](\\d{1,3}))?\\]"
private val TIMES = Regex(TIME)
private val TIMED_LINE = Regex("\\s*((?:$TIME\\s*)+)(.*)")
private val WORD_TIMES = Regex("<\\d+:\\d\\d(?:[.:]\\d+)?>\\s*")
private val OFFSET = Regex("\\[offset:\\s*([+-]?\\d+)\\s*\\]", RegexOption.IGNORE_CASE)

/** Reads plain words, or LRC, which has "[01:23.45]" before each line. Null if there are no words. */
fun parseLyrics(text: String): Lyrics? {
    val rows = text.trim('\uFEFF', '\u0000').replace("\r\n", "\n").replace('\r', '\n').trim().split('\n')
    val earlier = rows.firstNotNullOfOrNull { OFFSET.matchEntire(it.trim()) }?.groupValues?.get(1)?.toLongOrNull() ?: 0
    val timed = rows.mapNotNull(TIMED_LINE::matchEntire).flatMap { row ->
        val words = row.groupValues.last().replace(WORD_TIMES, "").trim()
        // A chorus can have several times before it.
        TIMES.findAll(row.groupValues[1]).map { time ->
            val (minutes, seconds, part) = time.destructured
            val at = (minutes.toLong() * 60 + seconds.toLong()) * 1000 + part.padEnd(3, '0').toLong()
            LyricLine((at - earlier).coerceAtLeast(0), words.ifEmpty { PAUSE })
        }
    }.sortedBy { it.at }
    // Some files have the same time before every line, which says nothing.
    if (timed.distinctBy { it.at }.size > 1) return Lyrics(timed, true)
    val plain = if (timed.isEmpty()) rows.map { LyricLine(0, it.trim()) } else timed.map { it.copy(at = 0) }
    return if (plain.all { it.text.isEmpty() || it.text == PAUSE }) null else Lyrics(plain, false)
}

/** What LRCLIB has for one recording. Either text may be empty. */
class FoundLyrics(val title: String, val artist: String, val durationMs: Long, val timed: String, val plain: String)

/** Those that are surely this song, the nearest in length first. */
fun sameRecording(song: Song, found: List<FoundLyrics>): List<FoundLyrics> {
    val matcher = Matcher(listOf(song))
    return found.filter { matcher.find(Track(it.title, listOf(it.artist), it.durationMs, null)).sure }
        .sortedBy { abs(it.durationMs - song.durationMs) }
}

/** Times only fit the same recording, so that has to be sure; words with times win over words without. */
fun bestLyrics(song: Song, found: List<FoundLyrics>): String? {
    val same = sameRecording(song, found)
    return same.firstOrNull { it.timed.isNotEmpty() && abs(it.durationMs - song.durationMs) <= 3_000 }?.timed
        ?: same.firstOrNull { it.plain.isNotEmpty() }?.plain
}

/**
 * Words with times from LRCLIB (lrclib.net), a free collection anyone can use. It is sent the song's title and
 * artist, nothing else. Answers are kept, so a song seen once works offline. Use it off the main thread.
 */
class LyricsFinder(context: Context) {
    private val folder = File(context.filesDir, "lyrics")

    private fun fileOf(song: Song) =
        File(folder, UUID.nameUUIDFromBytes("${song.artist}\n${song.title}\n${song.durationMs}".toByteArray()).toString())

    /** Null if nobody has added any. Throws without a connection. */
    fun find(song: Song) = parseLyrics(kept(fileOf(song), song) { bestLyrics(song, it) })

    /** [lyrics] with the pronunciation of Punjabi and Urdu lines. Without a connection, as far as the phone can tell. */
    fun withSounds(song: Song, lyrics: Lyrics): Lyrics {
        if (lyrics.lines.none { needsSound(it.text) }) return lyrics
        val latin = runCatching { kept(File(fileOf(song).path + ".latin"), song) { bestLatin(song, lyrics, it) } }
            .onFailure { Log.w("Lyrics", it) }.getOrNull()
        return addSounds(lyrics, latin?.let(::parseLyrics))
    }

    /** What [file] has, or else what [pick] takes from LRCLIB, which is kept there. Empty if there is nothing. */
    private fun kept(file: File, song: Song, pick: (List<FoundLyrics>) -> String?): String {
        // Someone may add the missing ones later.
        val known = file.isFile && (file.length() > 0 || System.currentTimeMillis() - file.lastModified() in 0..WEEK)
        if (known) return file.readText()
        val title = "track_name" to searchTitle(song.title)
        val singer = song.artists.firstOrNull()
        val text = singer?.let { pick(search(title, "artist_name" to it)) }
            ?: pick(search(title)) // Films' songs are often listed under another of their artists.
        return text.orEmpty().also { keep(file, it) }
    }

    private fun search(vararg fields: Pair<String, String>): List<FoundLyrics> {
        val answer = JSONArray(String(download("https://lrclib.net/api/search?" + form(*fields), "Spindle")))
        return (0 until answer.length()).map(answer::getJSONObject).map {
            fun text(name: String) = if (it.isNull(name)) "" else it.getString(name)
            FoundLyrics(text("trackName"), text("artistName"), (it.optDouble("duration", 0.0) * 1000).toLong(), text("syncedLyrics"), text("plainLyrics"))
        }
    }

    private fun keep(file: File, text: String) {
        val new = File.createTempFile("new", null, folder.apply { mkdirs() }) // Never leaves half a file.
        try {
            new.writeText(text)
            if (!new.renameTo(file)) throw IOException("Could not keep ${file.name}")
        } finally {
            new.delete()
        }
    }

    private companion object {
        const val WEEK = 7 * 24 * 60 * 60 * 1000L
    }
}
