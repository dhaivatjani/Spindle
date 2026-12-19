package com.localplayer

import android.app.Notification
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList

/**
 * Before Android 7 the system's media layout pins the title to the top and squeezes a timer in
 * beside it. There, this swaps in our own layout around the same buttons.
 */
@OptIn(UnstableApi::class)
class AlignedNotificationProvider(private val context: Context) : MediaNotification.Provider {
    private val standard = DefaultMediaNotificationProvider.Builder(context).build()
        .apply { setSmallIcon(R.drawable.ic_notification) } // Media3's own is black, unseen on Samsung's black bar.

    override fun createNotification(
        mediaSession: MediaSession,
        mediaButtonPreferences: ImmutableList<CommandButton>,
        actionFactory: MediaNotification.ActionFactory,
        onNotificationChangedCallback: MediaNotification.Provider.Callback
    ) = align(
        standard.createNotification(mediaSession, mediaButtonPreferences, actionFactory) {
            onNotificationChangedCallback.onNotificationChanged(align(it))
        }
    )

    override fun handleCustomCommand(session: MediaSession, action: String, extras: Bundle) =
        standard.handleCustomCommand(session, action, extras)

    @Suppress("DEPRECATION") // These fields are how Android 5 and 6 take a custom layout.
    private fun align(media: MediaNotification): MediaNotification {
        if (Build.VERSION.SDK_INT >= 24) return media
        val notification = media.notification
        val view = RemoteViews(context.packageName, R.layout.notification)
        view.setTextViewText(R.id.title, notification.extras.getCharSequence(Notification.EXTRA_TITLE))
        view.setTextViewText(R.id.artist, notification.extras.getCharSequence(Notification.EXTRA_TEXT))
        val cover = notification.largeIcon
        if (cover == null) view.setImageViewResource(R.id.cover, R.drawable.ic_no_cover)
        else view.setImageViewBitmap(R.id.cover, cover)
        for ((i, button) in listOf(R.id.button1, R.id.button2, R.id.button3).withIndex()) {
            val action = notification.actions?.getOrNull(i)
            view.setViewVisibility(button, if (action == null) View.GONE else View.VISIBLE)
            if (action == null) continue
            view.setImageViewResource(button, action.icon)
            view.setContentDescription(button, action.title)
            view.setOnClickPendingIntent(button, action.actionIntent)
        }
        notification.contentView = view
        notification.bigContentView = null
        // Our layout already holds the cover; a second copy only slows every update.
        notification.largeIcon = null
        notification.extras.remove(Notification.EXTRA_LARGE_ICON)
        return media
    }
}
