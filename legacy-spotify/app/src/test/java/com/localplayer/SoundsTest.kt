package com.localplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SoundsTest {
    @Test
    fun readsPunjabi() {
        val words = mapOf(
            "ਅੱਜ ਮੌਸਮ ਸੋਹਣਾ ਹੈ" to "ajj mausam sohna hai", "ਮੈਨੂੰ ਪਿਆਰ ਹੋਇਆ" to "mainu pyaar hoya", "ਦੁਨੀਆ ਕਿਉਂ ਕਰਦਾ" to "duniya kyun karda",
            "ਮੁਹੱਬਤ ਵਿੱਚ, ਨਦੀ!" to "muhabbat vich, nadi!", "ਜ਼ਿੰਦਗੀ ਸ਼ਹਿਰ" to "zindgi shahir", "Hey ਕੁੜੀਆਂ ੨੦" to "Hey kudiyaan 20", "ਪ੍ਰੀਤ" to "preet",
            "ਸੋਹਣੀਏ ਹਾਏ ਗਈ" to "sohniye haaye gayi", "ਗੱਭਰੂ 'ਚ ਜਿਵੇਂ ਹੱਥ" to "gabbhru 'ch jivein hath"
        )
        assertEquals(words.values.toList(), words.keys.map(::readPunjabi))
    }

    @Test
    fun readsUrdu() {
        val words = mapOf(
            "میں تجھے یاد کروں؟" to "main tujhe yaad karoon?", "دیوار، پسند" to "deewaar, pasand", "بہاریں آئیاں" to "bahaarein aayiyaan",
            "عجیب ستارہ" to "ajeeb sataara", "بُلاوے ربّا" to "bulaawe rabba", "Hey گھوڑے ۲۰" to "Hey ghode 20"
        )
        assertEquals(words.values.toList(), words.keys.map(::readUrdu))
    }

    private fun sounds(text: String, latin: String?) = addSounds(parseLyrics(text)!!, latin?.let(::parseLyrics)).lines.map { it.sound }

    @Test
    fun takesWhatSomeoneWrote() {
        val urdu = "[00:01.00]آج موسم اچھا ہے\n[00:05.00]راستہ لمبا ہے\n[00:09.00]Hello"
        assertEquals(listOf("Aaj mausam achha hai", "Raasta lamba hai", null), sounds(urdu, "[00:01.80]Aaj mausam achha hai\n[00:05.50]Raasta lamba hai\n[00:09.00]Hello"))
        assertEquals(listOf("Aaj mausam achha hai", "raasta lamba hai", null), sounds(urdu, "[00:00.90]Aaj mausam\n[00:02.50]achha hai"))
        // The chorus comes back, but the other version has it once.
        assertEquals("Raasta lamba hai", sounds("$urdu\n[01:05.00]راستہ لمبا ہے", "[00:05.50]Raasta lamba hai").last())
        for (note in listOf(" x (4)", " (x2)", " [2x]", " x3")) assertEquals("Aaj mausam achha hai", sounds(urdu, "[00:01.00]Aaj mausam achha hai$note")[0])
        // A translation, another part of the song, and nothing at all.
        assertEquals(listOf("aaj mosam acha hai", "raasta lamba hai", null), sounds(urdu, "[00:01.00]The weather is good today\n[00:30.00]Raasta lamba hai"))
        assertEquals(listOf("aaj mosam acha hai", "raasta lamba hai", null), sounds(urdu, null))
        assertEquals(listOf("raah lamma hai"), sounds("[00:01.00]ਰਾਹ ਲੰਮਾ ਹੈ\n[00:01.00]", null).take(1))
    }

    @Test
    fun picksTheFullestVersion() {
        val song = Song("", 0, "Song", "Singer", "", 0, 0, 200_000, 0)
        fun found(text: String) = FoundLyrics("Song", "Singer", 200_000, text, "")
        val own = "[00:01.00]آج موسم اچھا ہے\n[00:05.00]راستہ لمبا ہے"
        val full = "[00:01.00]Aaj mausam achha hai\n[00:05.00]Raasta lamba hai"
        val pick = bestLatin(song, parseLyrics(own)!!, listOf(found(own), found("[00:01.00]Aaj mausam achha hai\n[00:05.00]Hmm"), found(full)))
        assertEquals(full, pick)
        assertNull(bestLatin(song, parseLyrics(own)!!, listOf(found(own))))
    }
}
