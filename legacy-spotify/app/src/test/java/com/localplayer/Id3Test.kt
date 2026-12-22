package com.localplayer

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Test

class Id3Test {
    private val sound = byteArrayOf(0xFF.toByte(), 0xFB.toByte()) + ByteArray(5000) { it.toByte() }
    private val picture = ByteArray(300) { (it * 7).toByte() }

    private fun read(file: ByteArray) = Id3.read(ByteArrayInputStream(file))

    private fun edit(file: ByteArray, changes: Map<Field, String>, cover: ByteArray? = null) =
        ByteArrayOutputStream().also { copyWithTag(ByteArrayInputStream(file), read(file).with(changes, cover), it) }
            .toByteArray()

    private fun soundOf(file: ByteArray) = file.copyOfRange(read(file).oldSize, file.size)

    /** A tag by hand, as other programs write them. */
    private fun tagged(version: Int, vararg frames: Pair<String, ByteArray>, flags: Int = 0): ByteArray {
        val body = frames.fold(ByteArray(0)) { all, (id, data) ->
            val n = data.size
            val size = if (version == 4) byteArrayOf(0, 0, (n shr 7).toByte(), (n and 127).toByte())
            else byteArrayOf(0, 0, (n shr 8).toByte(), n.toByte())
            all + id.toByteArray() + size + ByteArray(2) + data
        } + ByteArray(50)
        return "ID3".toByteArray() + byteArrayOf(version.toByte(), 0, flags.toByte(), 0, 0, (body.size shr 7).toByte(), (body.size and 127).toByte()) + body + sound
    }

    @Test
    fun editsAndKeepsTheRest() {
        for (version in 3..4) {
            val old = tagged(
                version, "TIT2" to byteArrayOf(0) + "Old".toByteArray(), "TPE1" to byteArrayOf(3) + "Bj\u00f6rk\u0000".toByteArray(),
                "TDRC" to byteArrayOf(0) + "2011-03-15".toByteArray(), "POPM" to ByteArray(200) { 9 }
            )
            assertEquals("2011", read(old)[Field.YEAR])
            val new = edit(old, mapOf(Field.TITLE to "\u0928\u092f\u093e \u201cNew\u201d", Field.YEAR to "1999", Field.GENRE to "Filmi"), picture)
            val tag = read(new)
            assertEquals("\u0928\u092f\u093e \u201cNew\u201d", tag[Field.TITLE])
            assertEquals("Bj\u00f6rk", tag[Field.ARTIST])
            assertEquals("1999", tag[Field.YEAR])
            assertEquals("Filmi", tag[Field.GENRE])
            assertArrayEquals(picture, tag.cover)
            assertArrayEquals(sound, soundOf(new))
            assertEquals(true, String(new, Charsets.ISO_8859_1).contains("POPM"))
            assertEquals("", read(edit(new, mapOf(Field.GENRE to "")))[Field.GENRE])
        }
    }

    @Test
    fun readsLyrics() {
        val utf16 = { text: String -> byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE) }
        val words = "[Chorus]\n\u0928\u092f\u093e\n\nEnd"
        val wide = byteArrayOf(1) + "XXX".toByteArray() + utf16("\u0000") + utf16(words)
        val timed = byteArrayOf(3) + "engnote\u0000[00:01.50]One\r\n[00:04.00][01:04.00] Two\u0000".toByteArray()
        for (version in 3..4) {
            assertEquals(words, read(tagged(version, "USLT" to wide)).lyrics)
            assertEquals("[00:01.50]One\r\n[00:04.00][01:04.00] Two", read(tagged(version, "USLT" to timed)).lyrics)
            for (empty in listOf(ByteArray(0), byteArrayOf(0) + "eng\u0000".toByteArray())) {
                assertEquals(null, read(tagged(version, "USLT" to empty)).lyrics)
            }
        }
        assertEquals(null, read(sound).lyrics)
    }

    @Test
    fun addsATagWhereThereIsNone() {
        val new = edit(sound, mapOf(Field.TITLE to "First"))
        assertEquals("First", read(new)[Field.TITLE])
        assertArrayEquals(sound, soundOf(new))
    }

    @Test
    fun refusesWhatItCannotKeep() {
        val title = "TIT2" to byteArrayOf(0) + "Old".toByteArray()
        assertThrows(UnsupportedTag::class.java) { read(tagged(2, title)) }
        assertThrows(UnsupportedTag::class.java) { read(tagged(3, title, flags = 0x80)) }
        assertThrows(UnsupportedTag::class.java) { read(tagged(3, "tit2" to ByteArray(3))) }
        assertThrows(UnsupportedTag::class.java) { read("RIFFxxxxWAVE".toByteArray()) }
    }

    /** Optional: point SAMPLE_MP3S at a folder of real songs. */
    @Test
    fun keepsRealSongsIntact() {
        val folder = System.getenv("SAMPLE_MP3S")
        assumeTrue(folder != null)
        for (file in File(folder!!).listFiles()!!) {
            val old = file.readBytes()
            val new = edit(old, mapOf(Field.TITLE to "Changed"))
            assertEquals("Changed", read(new)[Field.TITLE])
            for (field in Field.entries - Field.TITLE) assertEquals(file.name, read(old)[field], read(new)[field])
            assertArrayEquals(read(old).cover, read(new).cover)
            assertArrayEquals(file.name, soundOf(old), soundOf(new))
        }
    }
}
