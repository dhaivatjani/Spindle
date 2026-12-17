package com.localplayer

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore.Audio.Media
import android.text.InputFilter
import android.text.InputType
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import java.io.ByteArrayOutputStream
import kotlin.concurrent.thread

/** Edits the info inside one song, or what all songs of an album share. */
class EditActivity : Activity() {
    private val albumId by lazy { intent.getLongExtra(ALBUM, -1) }
    private val fields by lazy {
        if (albumId < 0) Field.entries
        else listOf(Field.ALBUM, Field.ALBUM_ARTIST, Field.GENRE, Field.YEAR)
    }
    private val inputs = LinkedHashMap<Field, EditText>()
    private val coverView by lazy { findViewById<ImageView>(R.id.edit_cover) }
    private val wholeAlbum by lazy { findViewById<CheckBox>(R.id.whole_album) }
    private val progress by lazy { findViewById<TextView>(R.id.progress) }
    private var songs = emptyList<Song>()
    private var album = emptyList<Song>()
    private var before = emptyMap<Field, String>()
    private var picked: Uri? = null
    private var saving = false

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        applyOverrideConfiguration(Look.saved(base).configuration())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.edit)
        findViewById<TextView>(R.id.edit_heading).setText(if (albumId < 0) R.string.edit_song else R.string.edit_album)
        val form = findViewById<ViewGroup>(R.id.fields)
        for (field in fields) {
            val row = layoutInflater.inflate(R.layout.edit_field, form, false) as ViewGroup
            val label = row.getChildAt(0) as TextView
            val input = row.getChildAt(1) as EditText
            label.setText(field.label)
            input.id = FIRST_INPUT + field.ordinal // So Android can bring back what was typed.
            label.labelFor = input.id
            if (field == Field.YEAR) {
                input.inputType = InputType.TYPE_CLASS_NUMBER
                input.filters = arrayOf(InputFilter.LengthFilter(4))
            }
            form.addView(row)
            inputs[field] = input
        }
        findViewById<View>(R.id.cancel).setOnClickListener { finish() }
        findViewById<View>(R.id.save).setOnClickListener { save() }
        findViewById<View>(R.id.change_cover).setOnClickListener {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), PICTURE)
        }
        picked = savedInstanceState?.getString("picked")?.let(Uri::parse)
        setReady(false)
        thread { load(typed = savedInstanceState != null) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("picked", picked?.toString())
    }

    private fun load(typed: Boolean) {
        val found = runCatching {
            @Suppress("DEPRECATION")
            val chosen =
                if (albumId < 0) loadSongs(contentResolver, "${Media.DATA} = ?", intent.getStringExtra(SONG)!!)
                else loadSongs(contentResolver, "${Media.ALBUM_ID} = ?", albumId.toString())
            val tags = chosen.map { song -> openSong(contentResolver, song).use(Id3::read) }
            val whole = loadSongs(contentResolver, "${Media.ALBUM_ID} = ?", chosen[0].albumId.toString())
            val values = fields.associateWith { field -> tags.map { it[field] }.distinct() }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                songs = chosen
                album = whole
                before = values.mapValues { (_, all) -> all.singleOrNull().orEmpty() }
                for ((field, input) in inputs) {
                    if (!typed) input.setText(before[field])
                    if (values.getValue(field).size > 1) input.setHint(R.string.mixed)
                }
                // Without a tag Android makes up a title from the file name. Saving writes it down.
                if (!typed && albumId < 0 && Field.entries.all { before[it] == "" }) {
                    inputs.getValue(Field.TITLE).setText(chosen[0].title)
                }
                setReady(true)
            }
            picked ?: tags.firstNotNullOfOrNull { it.cover }
        }.onFailure {
            Log.w("EditActivity", it)
            runOnUiThread {
                toast(getString(R.string.cannot_edit))
                finish()
            }
        }.getOrNull()
        when (found) {
            is Uri -> showPicked(found)
            is ByteArray -> shrink(found)?.let { runOnUiThread { coverView.setImageBitmap(it) } }
        }
    }

    private fun setReady(ready: Boolean) {
        for (view in inputs.values + listOf(R.id.save, R.id.change_cover, R.id.whole_album).map { findViewById<View>(it) }) {
            view.isEnabled = ready
        }
    }

    private fun shrink(picture: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(picture, 0, picture.size, options)
        options.inSampleSize = sampleSize(options.outWidth, options.outHeight, 300)
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeByteArray(picture, 0, picture.size, options)
    }

    /** Off the main thread: pictures may come from slow places. */
    private fun showPicked(uri: Uri) {
        val picture = runCatching { decodeCover(contentResolver, uri, 300) }.getOrNull()
        runOnUiThread {
            if (picture == null) return@runOnUiThread toast(getString(R.string.bad_picture))
            picked = uri
            coverView.setImageBitmap(picture)
            if (albumId < 0 && album.size > 1) {
                wholeAlbum.text = resources.getQuantityString(R.plurals.cover_for_album, album.size, album.size)
                wholeAlbum.visibility = View.VISIBLE
            }
        }
    }

    @Deprecated("The replacement is a whole library")
    @Suppress("DEPRECATION")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        val uri = data?.data?.takeIf { result == RESULT_OK } ?: return
        if (request == PICTURE) {
            thread { showPicked(uri) }
        } else {
            contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            if (songs.isNotEmpty()) save(asked = true) // Else Android closed this screen meanwhile; Save works now.
        }
    }

    private fun save(asked: Boolean = false) {
        if (saving) return
        val changes = inputs.mapValues { it.value.text.toString().trim() }.filter { (field, text) -> text != before[field] }
        val cover = picked
        if (changes.isEmpty() && cover == null) return finish()
        val coverOnly = if (cover != null && albumId < 0 && wholeAlbum.isChecked) album.filter { it.id != songs[0].id } else emptyList()
        if ((songs + coverOnly).any { findSongFile(contentResolver, it.id) == null }) return askForFolder(asked)
        saving = true
        setReady(false)
        progress.visibility = View.VISIBLE
        thread { write(changes, cover, coverOnly) }
    }

    private fun askForFolder(again: Boolean) {
        AlertDialog.Builder(this)
            .setTitle(R.string.allow_folder)
            .setMessage(if (again) R.string.wrong_folder else R.string.allow_folder_note)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.continue_) { _, _ ->
                startActivityForResult(
                    Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                        .putExtra("android.content.extra.SHOW_ADVANCED", true), // Old Androids hide the SD card otherwise.
                    FOLDER
                )
            }
            .show()
    }

    @OptIn(UnstableApi::class)
    private fun write(changes: Map<Field, String>, cover: Uri?, coverOnly: List<Song>) {
        val picture = cover?.let { uri -> runCatching { jpeg(decodeCover(contentResolver, uri, 600)!!) }.getOrNull() }
        if (cover != null && picture == null) return runOnUiThread {
            toast(getString(R.string.bad_picture))
            saving = false
            progress.visibility = View.GONE
            setReady(true)
        }
        val all = songs + coverOnly
        val done = all.filterIndexed { i, song ->
            runOnUiThread { progress.text = getString(R.string.saving, i + 1, all.size) }
            runCatching { saveTag(contentResolver, song, if (i < songs.size) changes else emptyMap(), picture) }
                .onFailure { Log.w("EditActivity", "Could not save ${song.id}", it) }.isSuccess
        }
        if (done.isNotEmpty()) {
            rescan(applicationContext, done.map { it.id })
            @Suppress("DEPRECATION")
            fun reload() = done.flatMap { loadSongs(contentResolver, "${Media.DATA} = ?", it.id) }
            // Moving a song to another album can leave either one with the wrong cover.
            if (picture != null || Field.ALBUM in changes) {
                runCatching { forgetAlbumCovers(contentResolver, done + reload()) }.onFailure { Log.w("EditActivity", it) }
            }
            val fresh = reload()
            runOnUiThread { PlaybackService.update(fresh) }
        }
        runOnUiThread {
            toast(if (done.size == all.size) getString(R.string.saved) else getString(R.string.not_saved, all.size - done.size, all.size))
            if (done.isNotEmpty()) setResult(RESULT_OK)
            finish()
        }
    }

    private fun jpeg(picture: Bitmap): ByteArray {
        val scale = 1000f / maxOf(picture.width, picture.height)
        val small = if (scale >= 1) picture else Bitmap.createScaledBitmap(
            picture, (picture.width * scale).toInt().coerceAtLeast(1), (picture.height * scale).toInt().coerceAtLeast(1), true
        )
        return ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    @Deprecated("Still called because the manifest opts out of predictive back")
    @SuppressLint("GestureBackNavigation")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (!saving) super.onBackPressed()
    }

    private fun toast(text: String) = Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()

    companion object {
        private const val SONG = "song"
        private const val ALBUM = "album"
        private const val PICTURE = 1
        private const val FOLDER = 2
        private const val FIRST_INPUT = 1000

        fun forSong(context: Context, song: Song) = Intent(context, EditActivity::class.java).putExtra(SONG, song.id)
        fun forAlbum(context: Context, id: Long) = Intent(context, EditActivity::class.java).putExtra(ALBUM, id)
    }
}
