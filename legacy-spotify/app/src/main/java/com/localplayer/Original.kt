package com.localplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ImageButton
import android.widget.ImageView

/** The first look: rounded covers over a blurred backdrop. */
object Original : Design {
    private val rounded = listOf(
        R.id.mini, R.id.mini_cover, R.id.mini_peek_cover, R.id.cover_large, R.id.cover_peek
    )

    override fun setUp(root: View) {
        // shortcut: square corners before Android 5, which cannot clip to a shape.
        if (Build.VERSION.SDK_INT >= 21) for (id in rounded) root.findViewById<View?>(id)?.clipToOutline = true
    }

    @Suppress("DEPRECATION") // The replacement getColor needs Android 6.
    override fun tabMarker(tabs: ViewGroup) = TabLine(tabs, tabs.resources.getColor(R.color.accent))

    override fun bindRow(view: View, covers: Covers, uri: Uri?, coverSize: Int, playing: Boolean) {
        val cover = view.findViewById<ImageView>(R.id.cover)
        if (Build.VERSION.SDK_INT >= 21) cover.clipToOutline = true
        covers.into(cover, uri, coverSize)
        view.findViewById<View>(R.id.playing_mark).visibility = if (playing) View.VISIBLE else View.GONE
    }

    override fun showSong(sheet: View, mini: View, cover: Bitmap?, uri: Uri?) {
        val backdrop = sheet.findViewById<ImageView>(R.id.backdrop)
        if (cover == null) return backdrop.setImageDrawable(null)
        // Shrinking and stretching stands in for a real blur, which needs Android 12.
        val tiny = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(cover, 64, 64, true), 6, 6, true)
        backdrop.setImageBitmap(Bitmap.createScaledBitmap(tiny, 48, 48, true))
    }

    /** The cover sits back while paused and comes forward while playing. */
    override fun showPlaying(sheet: View, playing: Boolean) {
        val scale = if (playing) 1f else 0.82f
        sheet.findViewById<View>(R.id.cover_large).animate().scaleX(scale).scaleY(scale)
            .setDuration(350).setInterpolator(DecelerateInterpolator(2.5f))
    }

    @Suppress("DEPRECATION") // The replacement getColor needs Android 6.
    override fun showPanel(sheet: View, panel: Panel) {
        // Keeps the list and the words readable.
        sheet.findViewById<ImageView>(R.id.backdrop).setColorFilter(if (panel == Panel.COVER) 0 else 0x80000000.toInt())
        for ((id, its) in listOf(R.id.queue to Panel.QUEUE, R.id.lyrics to Panel.LYRICS)) {
            sheet.findViewById<ImageButton>(id)
                .setColorFilter(if (panel == its) sheet.resources.getColor(R.color.accent) else Color.WHITE)
        }
    }
}

/** A white line with a round handle, like Media3's own bar. */
class PlainScrub(context: Context, attrs: AttributeSet?) : ScrubBar(context, attrs) {
    override fun onDraw(canvas: Canvas) {
        val middle = height / 2f
        val half = dp(2.5f)
        paint.color = 0x40FFFFFF
        canvas.drawRect(paddingLeft.toFloat(), middle - half, width - paddingRight.toFloat(), middle + half, paint)
        paint.color = Color.WHITE
        val x = paddingLeft + playedX
        canvas.drawRect(paddingLeft.toFloat(), middle - half, x, middle + half, paint)
        canvas.drawCircle(x, middle, dp(if (isPressed) 8f else 6f), paint)
    }
}
