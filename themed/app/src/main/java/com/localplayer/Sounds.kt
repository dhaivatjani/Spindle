package com.localplayer

import java.text.Normalizer
import kotlin.math.abs

/** Punjabi and Urdu lines get their pronunciation in English letters. */

private val PUNJABI = Regex("[\u0A00-\u0A7F]+")
private val URDU = Regex("[\u0600-\u06FF\u0750-\u077F\uFB50-\uFDFF\uFE70-\uFEFF]")

/** "x (4)", "(x2)" or "[2x]" after a line: sing it that often. */
private val TIMES_SUNG = Regex("\\s*(?:[(\\[]\\s*)?(?:\\b[xX]\\s*\\(?\\d+|\\b\\d+\\s*[xX])\\s*[)\\]]*\\s*$")

fun needsSound(text: String) = PUNJABI.containsMatchIn(text) || URDU.containsMatchIn(text)

/** How close in time two versions' lines have to be to be the same line, in milliseconds. */
private const val NEAR = 3_000

/** How much earlier than ours a line may start and still belong to ours. */
private const val EARLY = 600

/** How much of two lines' consonants has to agree. Rules out translations and other lines. */
private const val ALIKE = 0.6

/**
 * Puts the pronunciation at the lines that need one: from [latin], the same song written by someone in English letters,
 * or else worked out by the app.
 */
fun addSounds(lyrics: Lyrics, latin: Lyrics?): Lyrics {
    val written = latin?.lines.orEmpty().filterNot { needsSound(it.text) }
        .map { it.copy(text = it.text.replace(TIMES_SUNG, "")) }.map { it to skeleton(it.text) }.filter { it.second.isNotEmpty() }
    val sameTimes = lyrics.timed && latin?.timed == true
    val heard = lyrics.lines.mapIndexed { i, line ->
        if (!needsSound(line.text)) return@mapIndexed null
        val own = skeleton(line.text)
        val near = (if (sameTimes) written.filter { abs(it.first.at - line.at) <= NEAR } else written).toMutableList()
        if (sameTimes) {
            // The other version may have split this line in two.
            val end = lyrics.lines.getOrNull(i + 1)?.at ?: Long.MAX_VALUE
            val parts = written.filter { it.first.at + EARLY in line.at until end }
            if (parts.size > 1) near += line.copy(text = parts.joinToString(" ") { it.first.text }) to parts.joinToString("") { it.second }
        }
        val best = near.map { it.first to likeness(own, it.second) }.filter { it.second >= ALIKE }
            .maxWithOrNull(compareBy({ it.second }, { -abs(it.first.at - line.at) }))
        best?.first?.text
    }
    // Many versions write a chorus only once.
    val repeated = lyrics.lines.zip(heard).filter { it.second != null }.associate { (line, sound) -> line.text to sound }
    return lyrics.copy(lines = lyrics.lines.mapIndexed { i, line ->
        val sound = heard[i] ?: repeated[line.text]
        if (needsSound(line.text)) line.copy(sound = sound ?: readUrdu(readPunjabi(line.text))) else line
    })
}

/** The one of [found] that has the most of the song's words in English letters, or null. */
fun bestLatin(song: Song, lyrics: Lyrics, found: List<FoundLyrics>): String? {
    // Compares only what someone wrote, not what the app works out for the rest.
    val made = addSounds(lyrics, null).lines
    return sameRecording(song, found).flatMap { listOf(it.timed, it.plain) }.filter(String::isNotEmpty).distinct()
        .map { text -> text to addSounds(lyrics, parseLyrics(text)).lines.zip(made).count { (a, b) -> a.sound != b.sound } }
        .filter { it.second > 0 }.maxByOrNull { it.second }?.first
}

/** A line's consonants, with those people spell differently made the same. */
private fun skeleton(text: String): String {
    val latin = readPunjabi(text).map { URDU_CONSONANTS[it] ?: it }.joinToString("")
    return Normalizer.normalize(latin, Normalizer.Form.NFD).lowercase().mapNotNull { SAME[it] }.joinToString("")
}

/** From 0 to 1: how much of the longer text is in the other one too, in the same order. */
private fun likeness(a: String, b: String): Double {
    if (a.isEmpty() || b.isEmpty()) return 0.0
    var row = IntArray(b.length + 1)
    for (x in a) {
        val next = IntArray(b.length + 1)
        for (i in b.indices) next[i + 1] = if (x == b[i]) row[i] + 1 else maxOf(row[i + 1], next[i])
        row = next
    }
    return row.last().toDouble() / maxOf(a.length, b.length)
}

private val SAME = ("bcdfgjklmnpqrstxz".associateWith { it }) + mapOf('f' to 'p', 'q' to 'k', 'x' to 'k', 'z' to 'j')

private val URDU_CONSONANTS = listOf(
    "ب" to "b", "پ" to "p", "تٹطة" to "t", "ثسصش" to "s", "جذزژضظ" to "j", "چ" to "c", "خکكق" to "k", "دڈ" to "d", "رڑ" to "r",
    "غگ" to "g", "ف" to "p", "ل" to "l", "م" to "m", "نںݨ" to "n"
).flatMap { (letters, sound) -> letters.map { it to sound } }.toMap()

private val CONSONANTS = mapOf(
    'ਕ' to "k", 'ਖ' to "kh", 'ਗ' to "g", 'ਘ' to "gh", 'ਙ' to "ng", 'ਚ' to "ch", 'ਛ' to "chh", 'ਜ' to "j", 'ਝ' to "jh", 'ਞ' to "n",
    'ਟ' to "t", 'ਠ' to "th", 'ਡ' to "d", 'ਢ' to "dh", 'ਣ' to "n", 'ਤ' to "t", 'ਥ' to "th", 'ਦ' to "d", 'ਧ' to "dh", 'ਨ' to "n",
    'ਪ' to "p", 'ਫ' to "ph", 'ਬ' to "b", 'ਭ' to "bh", 'ਮ' to "m", 'ਯ' to "y", 'ਰ' to "r", 'ਲ' to "l", 'ਵ' to "v", 'ੜ' to "d",
    'ਸ' to "s", 'ਹ' to "h"
)
private val DOTTED = mapOf("s" to "sh", "j" to "z", "ph" to "f")
private val VOWELS = mapOf(
    'ਅ' to "a", 'ਆ' to "aa", 'ਇ' to "i", 'ਈ' to "ee", 'ਉ' to "u", 'ਊ' to "oo", 'ਏ' to "e", 'ਐ' to "ai", 'ਓ' to "o", 'ਔ' to "au"
)
private val SIGNS = mapOf(
    '\u0A3E' to "aa", '\u0A3F' to "i", '\u0A40' to "ee", '\u0A41' to "u", '\u0A42' to "oo",
    '\u0A47' to "e", '\u0A48' to "ai", '\u0A4B' to "o", '\u0A4C' to "au"
)

/** A consonant and its vowel. [vowel] is null where the letters say nothing, which is an "a" or silence, and empty if silent. */
class Syllable(var consonant: String, var vowel: String?, var doubled: Boolean) {
    var nasal = false
}

/** Writes Punjabi words in English letters the way people text them; everything else stays. */
fun readPunjabi(text: String) = PUNJABI.replace(Normalizer.normalize(text, Normalizer.Form.NFD)) { readWord(it.value) }

private fun readWord(word: String): String {
    val all = ArrayList<Syllable>()
    val rest = StringBuilder()
    var doubled = false
    for (letter in word) {
        val consonant = CONSONANTS[letter]
        val vowel = VOWELS[letter]
        val last = all.lastOrNull()
        when {
            consonant != null || vowel != null -> {
                all += Syllable(consonant.orEmpty(), vowel, doubled)
                doubled = false
            }
            letter == '\u0A71' -> doubled = true
            letter in '੦'..'੯' -> rest.append('0' + (letter - '੦'))
            last == null -> Unit
            letter == '\u0A3C' -> last.consonant = DOTTED[last.consonant] ?: last.consonant
            letter == '\u0A4D' -> last.vowel = ""
            letter == '\u0A70' || letter == '\u0A02' -> last.nasal = true
            else -> SIGNS[letter]?.let { last.vowel = it }
        }
    }
    return readSyllables(all) + rest
}

/** Fills in the vowels the letters leave out, and joins it all. */
fun readSyllables(all: List<Syllable>): String {
    // The unwritten "a" is silent at the end of a word, and between two syllables that are both spoken.
    for (i in all.indices.reversed()) {
        val it = all[i]
        if (it.vowel != null) continue
        val next = all.getOrNull(i + 1)
        val silent = next == null || i > 0 && all[i - 1].vowel != "" && next.vowel != "" && next.consonant != "" && !next.doubled
        it.vowel = if (silent && !it.nasal) "" else "a"
    }
    return all.indices.joinToString("") { i -> read(all, i) }
}

private fun read(all: List<Syllable>, i: Int): String {
    val it = all[i]
    val next = all.getOrNull(i + 1)
    val vowel = it.vowel.orEmpty()
    val afterVowel = i > 0 && all[i - 1].vowel != ""
    val beforeVowel = next?.consonant == ""
    val glides = beforeVowel && next!!.vowel!!.first() in "aou"
    val spoken = when {
        glides && vowel == "i" -> if (it.consonant == "" && afterVowel || i + 1 < all.lastIndex || next!!.nasal) "y" else "iy"
        beforeVowel && vowel == "ee" -> "iy"
        beforeVowel && vowel != "i" && next!!.vowel!!.startsWith("e") -> vowel + "y"
        next != null -> vowel
        vowel == "ee" -> "i"
        vowel == "oo" -> "u"
        vowel == "aa" && !it.nasal && (i > 0 || it.consonant != "") -> "a"
        vowel == "e" && it.nasal -> "ei"
        else -> vowel
    }
    val nose = when {
        !it.nasal || next == null && vowel == "oo" -> "" // ਤੂੰ, ਨੂੰ
        next != null && next.consonant.take(1) in listOf("p", "b", "m") -> "m"
        else -> "n"
    }
    val twice = it.doubled && !it.consonant.startsWith("ch") && (next != null || it.consonant.length == 1)
    return (if (twice) it.consonant.take(1) else "") + it.consonant + spoken + nose
}
