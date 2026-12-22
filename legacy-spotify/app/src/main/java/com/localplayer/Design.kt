package com.localplayer

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton

/** What the player shows above the song's name. */
enum class Panel { COVER, QUEUE, LYRICS }

/** What a theme does beyond its resources. */
interface Design {
    /** Runs once for the screen. */
    fun setUp(root: View) = Unit
    fun arrange(tabs: ViewGroup, landscape: Boolean) = Unit
    /** What points at the open tab, if it is more than the colour of its name. */
    fun tabMarker(tabs: ViewGroup): TabMarker? = null
    fun bindRow(view: View, covers: Covers, uri: Uri?, coverSize: Int, playing: Boolean)
    /** For the numbered songs of an album page. */
    fun bindTrack(view: View, covers: Covers, uri: Uri?, playing: Boolean) = Unit

    fun bindTile(view: View, covers: Covers, uri: Uri?, coverSize: Int) {
        if (Build.VERSION.SDK_INT >= 21) view.clipToOutline = true // shortcut: square corners on older phones.
        covers.into(view.findViewById(R.id.cover), uri, coverSize)
    }

    fun showSong(sheet: View, mini: View, cover: Bitmap?, uri: Uri?) = Unit
    fun showPlaying(sheet: View, playing: Boolean) = Unit

    fun showPanel(sheet: View, panel: Panel) {
        sheet.findViewById<ImageButton>(R.id.queue)
            .setImageResource(if (panel == Panel.QUEUE) R.drawable.ic_queue_on else R.drawable.ic_queue)
        sheet.findViewById<ImageButton>(R.id.lyrics)
            .setImageResource(if (panel == Panel.LYRICS) R.drawable.ic_lyrics_on else R.drawable.ic_lyrics)
        // Big titles make room for the list or the words.
        sheet.findViewById<View>(R.id.sheet_title).isActivated = panel != Panel.COVER
    }
}

/**
 * The themes to choose from. Big Type is the plain res folders. The others replace it from folders
 * ending in -mcc802 and so on: that qualifier is meant for phone networks, but no country code starts
 * with 8, and it lets Android swap layouts, colours, icons and words together.
 * A resource added for one theme therefore needs a copy in the others' folders if it should differ.
 */
enum class Look(val label: Int, private val mcc: Int, val design: Design) {
    DEFAULT(R.string.theme_default, 804, Original),
    // Its resources have no code, but 0 means "keep the last one" to Android 4.1 and older.
    BIG_TYPE(R.string.theme_big_type, 801, BigType),
    CRATE(R.string.theme_crate, 802, Crate),
    DIAL(R.string.theme_dial, 803, Dial);

    /** Only holds the theme, so rotation and text size still come from the phone. */
    fun configuration() = Configuration().also {
        it.fontScale = 0f // Otherwise this counts as a choice of normal size before Android 8.
        it.mcc = mcc
    }

    /**
     * A context in this look. Before Android 4.2 there is no way to make one, so the app's own
     * resources take the look; then call it again after every configuration change.
     */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 17) return base.createConfigurationContext(configuration())
        val resources = base.resources
        @Suppress("DEPRECATION")
        resources.updateConfiguration(Configuration(resources.configuration).also { it.mcc = mcc }, resources.displayMetrics)
        forgetDrawn(resources)
        return base
    }

    /**
     * Android 4.1 and older keep shapes already drawn, with the last look's colours in them: a tile
     * came back in Dial's colours in Default. Its caches have no public way to be emptied.
     */
    private fun forgetDrawn(resources: android.content.res.Resources) {
        for (name in listOf("mDrawableCache", "mColorDrawableCache", "mColorStateListCache")) runCatching {
            val cache = android.content.res.Resources::class.java.getDeclaredField(name).apply { isAccessible = true }.get(resources)
            cache?.javaClass?.getMethod("clear")?.invoke(cache)
        }
    }

    companion object {
        private fun settings(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

        fun saved(context: Context) =
            settings(context).getString("theme", null).let { name -> entries.find { it.name == name } } ?: DEFAULT

        fun save(context: Context, look: Look) = settings(context).edit().putString("theme", look.name).apply()
    }
}

/** Whether the screen is closing or gone, which Android 4.1 and older can only partly tell. */
fun Activity.isGone() = if (Build.VERSION.SDK_INT >= 17) isDestroyed else isFinishing

/** Closes a cursor after use: before Android 4.1 it is not Closeable. */
inline fun <C : android.database.Cursor?, R> C.useCursor(block: (C) -> R): R = try {
    block(this)
} finally {
    this?.close()
}
