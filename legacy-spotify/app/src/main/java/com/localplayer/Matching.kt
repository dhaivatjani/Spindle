package com.localplayer

import java.text.Normalizer
import kotlin.math.abs

/** A song on a Spotify playlist. Only kept while it is on the screen. */
class Track(val title: String, val artists: List<String>, val durationMs: Long, val link: String?)

/** The [song] on this phone for a [track]. If not [sure], the person has to say so. */
class Match(val track: Track, val song: Song?, val sure: Boolean)

private val MARKS = Regex("\\p{M}+")
private val QUOTES = Regex("['’‘`]")
private val OTHER = Regex("[^\\p{L}\\p{N}\\p{M}]+")
private val BRACKETS = Regex("[(\\[]([^)\\]]*)[)\\]]?")
private val GUESTS = Regex("\\s(?:feat|ft|featuring)\\.?\\s.*", RegexOption.IGNORE_CASE)

/** Says who else sings or where the song is from, not that it sounds different. */
private val NOISE = Regex(
    "^\\s*(?:feat|ft|featuring|with|from)\\b.*|.*\\b(?:remaster(?:ed)?|soundtrack|bonus track|album version|single version|title track)\\b.*",
    RegexOption.IGNORE_CASE
)

/** Words that mean another recording. */
private val KINDS = setOf(
    "acoustic", "club", "cover", "dance", "demo", "duet", "edit", "encore", "extended", "female", "instrumental",
    "karaoke", "live", "lofi", "male", "mix", "radio", "recreated", "remix", "reprise", "reprised", "slowed",
    "sped", "unplugged", "version"
)

/** Small letters without accents or signs, so "Beyoncé" is "beyonce". Other alphabets keep their vowel signs. */
private fun simple(text: String): String {
    val plain = text.replace(QUOTES, "").replace("&", " and ")
    val latin = Normalizer.normalize(plain, Normalizer.Form.NFD).let { if (it.any { c -> c in 'a'..'z' || c in 'A'..'Z' }) it.replace(MARKS, "") else it }
    return latin.lowercase().replace(OTHER, " ").trim()
}

/** Whether two names differ only in accents, signs, capitals or spaces: "100 RBH" is "100RBH", "A.R. Rahman" is "AR Rahman". */
fun sameName(a: String, b: String) = simple(a).replace(" ", "") == simple(b).replace(" ", "")

private class Name(title: String) {
    private val extras = BRACKETS.findAll(title).map { it.groupValues[1] } +
        BRACKETS.replace(title, " ").split(" - ").drop(1)
    private val words = extras.filterNot(NOISE::matches).flatMap { simple(it).split(' ') }
        .filter(String::isNotEmpty).toSet()

    val main = simple(BRACKETS.replace(title, " ").split(" - ")[0].replace(GUESTS, "")).ifEmpty { simple(title) }
    val extra = words - "version"
    val kinds = words intersect KINDS
}

/** A title without guests, brackets and signs, for looking it up elsewhere. */
fun searchTitle(title: String) = Name(title).main

private fun people(names: List<String>) =
    names.flatMap { it.split(", ", "; ", " & ", " feat. ", " ft. ") }.map(::simple).filter(String::isNotEmpty).toSet()

/** How many letters have to change to turn [a] into [b]. */
fun typos(a: String, b: String): Int {
    var last = IntArray(b.length + 1) { it }
    for (i in a.indices) {
        val row = IntArray(b.length + 1)
        row[0] = i + 1
        for (j in b.indices) row[j + 1] = minOf(row[j] + 1, last[j + 1] + 1, last[j] + if (a[i] == b[j]) 0 else 1)
        last = row
    }
    return last[b.length]
}

/** Finds Spotify's songs among those on the phone. */
class Matcher(songs: List<Song>) {
    private class Known(val song: Song) {
        val name = Name(song.title)
        val people = people(song.artists)
    }

    private val all = songs.map(::Known)
    private val byName = all.groupBy { it.name.main }
    private val byPerson = all.flatMap { known -> known.people.map { it to known } }.groupBy({ it.first }, { it.second })

    fun find(track: Track): Match {
        val name = Name(track.title)
        val people = people(track.artists)
        fun Known.apart() = abs(song.durationMs - track.durationMs)

        val same = byName[name.main].orEmpty()
        val sure = same.filter {
            it.people.any(people::contains) &&
                (it.name.extra == name.extra && it.apart() <= 10_000 || it.name.kinds == name.kinds && it.apart() <= 3_000)
        }.minWithOrNull(compareBy({ it.name.extra != name.extra }, { it.apart() }))
        if (sure != null) return Match(track, sure.song, true)

        val maybe = same.filter { it.people.any(people::contains) || it.apart() <= 3_000 }
            .minWithOrNull(compareBy({ it.people.none(people::contains) }, { it.apart() > 3_000 }, { it.name.kinds != name.kinds }, { it.apart() }))
            // The same Hindi or Punjabi title is often spelled in more than one way.
            ?: people.flatMap { byPerson[it].orEmpty() }
                .filter { it.apart() <= 3_000 && typos(it.name.main, name.main) <= maxOf(it.name.main.length, name.main.length) / 4 }
                .minByOrNull { typos(it.name.main, name.main) }
        return Match(track, maybe?.song, false)
    }
}
