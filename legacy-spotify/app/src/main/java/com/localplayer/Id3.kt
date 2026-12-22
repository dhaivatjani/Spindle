package com.localplayer

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** What can be edited, with the ID3 frames that hold it. The first one found is shown. */
enum class Field(val label: Int, vararg val frames: String) {
    TITLE(R.string.tag_title, "TIT2"),
    ARTIST(R.string.tag_artist, "TPE1"),
    ALBUM(R.string.tag_album, "TALB"),
    ALBUM_ARTIST(R.string.tag_album_artist, "TPE2"),
    GENRE(R.string.tag_genre, "TCON"),
    YEAR(R.string.tag_year, "TDRC", "TYER"),
    TRACK(R.string.tag_track, "TRCK"),
    DISC(R.string.tag_disc, "TPOS"),
    COMPOSER(R.string.tag_composer, "TCOM")
}

/** The file has tags this cannot rewrite without risking a loss, so it is left alone. */
class UnsupportedTag(message: String) : IOException(message)

private class Frame(val id: String, val flags: Int, val data: ByteArray)

/**
 * The ID3 tag at the start of an MP3. Frames that are not edited are kept byte for byte.
 * [oldSize] is how much of the file it fills; the sound follows.
 * shortcut: only plain ID3v2.3 and v2.4, which is what nearly every file has; others are refused.
 */
class Id3 private constructor(private val version: Int, val oldSize: Int, private val frames: List<Frame>) {
    operator fun get(field: Field): String {
        val frame = field.frames.firstNotNullOfOrNull { id -> frames.find { it.id == id } } ?: return ""
        val text = text(frame)
        return if (field == Field.YEAR) text.take(4) else text // Some hold a full date.
    }

    /** The picture inside an APIC frame: encoding, type name, 0, kind, description, 0, picture. */
    val cover: ByteArray?
        get() {
            val data = frames.find { it.id == "APIC" && it.flags and 0xFF == 0 }?.data ?: return null
            var at = 1
            while (at < data.size && data[at] != ZERO) at++
            at += 2
            if (data[0] in 1..2) {
                while (at + 1 < data.size && (data[at] != ZERO || data[at + 1] != ZERO)) at += 2
                at += 2
            } else {
                while (at < data.size && data[at] != ZERO) at++
                at++
            }
            return if (at < data.size) data.copyOfRange(at, data.size) else null
        }

    /** The words inside a USLT frame: alphabet, language (3 letters), description, 0, words. For [parseLyrics]. */
    val lyrics: String?
        get() = frames.filter { it.id == "USLT" }.firstNotNullOfOrNull { frame ->
            decode(frame, 4).substringAfter('\u0000').trim('\uFEFF', '\u0000').trim().ifEmpty { null }
        }

    /** An empty text removes the field. [cover] is a JPEG and replaces every picture. */
    fun with(changes: Map<Field, String>, cover: ByteArray? = null): Id3 {
        val replaced = changes.keys.flatMap { it.frames.toList() } + listOfNotNull("APIC".takeIf { cover != null })
        val added = changes.filterValues(String::isNotEmpty).map { (field, text) ->
            val id = if (field == Field.YEAR && version == 3) "TYER" else field.frames[0]
            // UTF-16 with a byte order mark, the one full alphabet both versions know.
            Frame(id, 0, byteArrayOf(1, 0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE) + ByteArray(2))
        } + listOfNotNull(cover?.let { Frame("APIC", 0, byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, 3, 0) + it) })
        return Id3(version, oldSize, added.filter { it.id != "APIC" } + frames.filter { it.id !in replaced } + added.filter { it.id == "APIC" })
    }

    fun toBytes(): ByteArray {
        val body = ByteArrayOutputStream()
        for (frame in frames) {
            body.write(frame.id.toByteArray(Charsets.ISO_8859_1))
            body.write(if (version == 4) sevenBit(frame.data.size) else eightBit(frame.data.size))
            body.write(frame.flags shr 8)
            body.write(frame.flags)
            body.write(frame.data)
        }
        body.write(ByteArray(2048)) // Room for other editors to grow the tag in place.
        return "ID3".toByteArray() + byteArrayOf(version.toByte(), 0, 0) + sevenBit(body.size()) + body.toByteArray()
    }

    companion object {
        private const val ZERO: Byte = 0

        fun read(input: InputStream): Id3 {
            val data = DataInputStream(input)
            val header = ByteArray(10)
            data.readFully(header)
            if (String(header, 0, 3, Charsets.ISO_8859_1) != "ID3") {
                // An MP3 without a tag starts straight with sound.
                if (header[0] != 0xFF.toByte() || header[1].toInt() and 0xE0 != 0xE0) throw UnsupportedTag("Not an MP3")
                return Id3(3, 0, emptyList())
            }
            val version = header[3].toInt()
            if (version !in 3..4 || header[5] != ZERO) throw UnsupportedTag("ID3v2.$version, flags ${header[5]}")
            val size = sevenBit(header, 6)
            if (size > 32 shl 20) throw UnsupportedTag("Tag of $size bytes")
            val tag = ByteArray(size)
            data.readFully(tag)
            val frames = ArrayList<Frame>()
            var at = 0
            while (at < size && tag[at] != ZERO) {
                if (at + 10 > size) throw UnsupportedTag("Cut off")
                val id = String(tag, at, 4, Charsets.ISO_8859_1)
                val length = if (version == 4) sevenBit(tag, at + 4) else eightBit(tag, at + 4)
                if (!FRAME_ID.matches(id) || length < 0 || length > size - at - 10) throw UnsupportedTag("Bad frame $id")
                val flags = (tag[at + 8].toInt() and 0xFF shl 8) or (tag[at + 9].toInt() and 0xFF)
                at += 10
                frames.add(Frame(id, flags, tag.copyOfRange(at, at + length)))
                at += length
            }
            // Anything after the frames should be empty, or the sizes were misread.
            if ((at until size).any { tag[it] != ZERO }) throw UnsupportedTag("Data after the frames")
            return Id3(version, size + 10, frames)
        }

        private val FRAME_ID = Regex("[A-Z0-9]{4}")

        /** Version 2.4 separates several values with a zero. */
        private fun text(frame: Frame) = decode(frame, 1).split('\u0000')
            .map { it.removePrefix("\uFEFF").trim() }.filter(String::isNotEmpty).joinToString("; ")

        /** The text from [start] on, in the alphabet the first byte names. */
        private fun decode(frame: Frame, start: Int): String {
            if (frame.flags and 0xFF != 0) throw UnsupportedTag("Packed ${frame.id}")
            if (frame.data.size <= start) return ""
            val charset = when (frame.data[0].toInt()) {
                0 -> Charsets.ISO_8859_1
                1 -> Charsets.UTF_16
                2 -> Charsets.UTF_16BE
                3 -> Charsets.UTF_8
                else -> throw UnsupportedTag("Unknown alphabet in ${frame.id}")
            }
            return String(frame.data, start, frame.data.size - start, charset)
        }

        private fun eightBit(b: ByteArray, at: Int) = (0..3).fold(0) { sum, i -> sum shl 8 or (b[at + i].toInt() and 0xFF) }

        private fun sevenBit(b: ByteArray, at: Int) = (0..3).fold(0) { sum, i ->
            if (b[at + i] < 0) throw UnsupportedTag("Bad size")
            sum shl 7 or b[at + i].toInt()
        }

        private fun eightBit(n: Int) = ByteArray(4) { (n shr 8 * (3 - it)).toByte() }
        private fun sevenBit(n: Int) = ByteArray(4) { (n shr 7 * (3 - it) and 0x7F).toByte() }
    }
}

/** Copies an MP3 with a new tag. The sound is copied untouched. Returns the size of the copy. */
fun copyWithTag(source: InputStream, tag: Id3, target: OutputStream): Long {
    val bytes = tag.toBytes()
    DataInputStream(source).readFully(ByteArray(tag.oldSize))
    target.write(bytes)
    return bytes.size + source.copyTo(target, 256 * 1024)
}
