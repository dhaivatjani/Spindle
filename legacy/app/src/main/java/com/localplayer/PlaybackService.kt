package com.localplayer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.RemoteControlClient
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import java.util.concurrent.Executors

/**
 * Keeps music playing in the background, with controls in the notification, on the lock screen
 * and on headphones. The player itself lives as long as the app does, so the screen and this
 * share it directly.
 */
@Suppress("DEPRECATION") // RemoteControlClient is how Android 4 shows the lock screen controls.
class PlaybackService : Service() {
    private val player get() = player(this)
    private val audio by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private val buttons by lazy { ComponentName(this, MediaButtons::class.java) }
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var lockScreen: RemoteControlClient
    private var cover: Bitmap? = null
    private var coverFor: String? = null
    private var foreground = false

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        audio.registerMediaButtonEventReceiver(buttons)
        val press = Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(buttons)
        lockScreen = RemoteControlClient(PendingIntent.getBroadcast(this, 0, press, IMMUTABLE))
        lockScreen.setTransportControlFlags(
            RemoteControlClient.FLAG_KEY_MEDIA_PLAY or RemoteControlClient.FLAG_KEY_MEDIA_PAUSE or
                RemoteControlClient.FLAG_KEY_MEDIA_PLAY_PAUSE or RemoteControlClient.FLAG_KEY_MEDIA_NEXT or
                RemoteControlClient.FLAG_KEY_MEDIA_PREVIOUS
        )
        audio.registerRemoteControlClient(lockScreen)
        player.addListener(listener)
        show()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            PLAY_PAUSE -> if (player.playWhenReady) player.pause() else player.play()
            NEXT -> player.seekToNextMediaItem()
            PREVIOUS -> player.seekToPreviousMediaItem()
            CLOSE -> {
                player.pause()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        player.removeListener(listener)
        audio.unregisterRemoteControlClient(lockScreen)
        audio.unregisterMediaButtonEventReceiver(buttons)
        stopForeground(true)
        worker.shutdownNow()
        super.onDestroy()
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = show()
        override fun onTimelineChanged(reason: Int) = show()
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = show()
    }

    /** Brings the notification and lock screen up to date with the player. */
    private fun show() {
        val item = player.currentMediaItem ?: return stopSelf()
        val playing = player.playWhenReady
        lockScreen.setPlaybackState(
            if (playing) RemoteControlClient.PLAYSTATE_PLAYING else RemoteControlClient.PLAYSTATE_PAUSED
        )
        if (coverFor != item.mediaId) {
            coverFor = item.mediaId
            cover = null
            val uri = item.mediaMetadata.artworkUri
            worker.execute {
                val loaded = smallCover(contentResolver, uri)
                main.post { if (coverFor == item.mediaId && loaded != null) { cover = loaded; show() } }
            }
        }
        lockScreen.editMetadata(true)
            .putString(MediaMetadataRetriever.METADATA_KEY_TITLE, item.mediaMetadata.title?.toString())
            .putString(MediaMetadataRetriever.METADATA_KEY_ARTIST, item.mediaMetadata.artist?.toString())
            .putBitmap(RemoteControlClient.MetadataEditor.BITMAP_KEY_ARTWORK, cover)
            .apply()
        val notification = notification(item, playing)
        if (playing) {
            startForeground(ID, notification)
            foreground = true
        } else {
            // Paused: it may be swiped away, and Android may stop the music service.
            if (foreground) stopForeground(false)
            foreground = false
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ID, notification)
        }
    }

    private fun notification(item: MediaItem, playing: Boolean): Notification {
        val view = RemoteViews(packageName, R.layout.notification)
        view.setTextViewText(R.id.title, item.mediaMetadata.title)
        view.setTextViewText(R.id.artist, item.mediaMetadata.artist ?: getString(R.string.unknown_artist))
        cover?.let { view.setImageViewBitmap(R.id.cover, it) } ?: view.setImageViewResource(R.id.cover, R.drawable.ic_no_cover)
        fun button(id: Int, icon: Int, label: Int, action: String) {
            view.setViewVisibility(id, View.VISIBLE)
            view.setImageViewResource(id, icon)
            view.setContentDescription(id, getString(label))
            view.setOnClickPendingIntent(id, PendingIntent.getService(this, id, Intent(action, null, this, javaClass), IMMUTABLE))
        }
        button(R.id.button1, R.drawable.ic_previous, R.string.exo_controls_previous_description, PREVIOUS)
        if (playing) button(R.id.button2, R.drawable.ic_pause, R.string.exo_controls_pause_description, PLAY_PAUSE)
        else button(R.id.button2, R.drawable.ic_play, R.string.exo_controls_play_description, PLAY_PAUSE)
        button(R.id.button3, R.drawable.ic_next, R.string.exo_controls_next_description, NEXT)
        val openApp = PendingIntent.getActivity(this, 0, Intent(ACTION_SHOW_PLAYER, null, this, MainActivity::class.java), IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
            Notification.Builder(this, CHANNEL)
        } else Notification.Builder(this)
        return builder
            .setSmallIcon(R.drawable.ic_notification) // White on clear: ic_play is dark in most looks, unseen on a black bar.
            .setContent(view)
            .setContentIntent(openApp)
            .setDeleteIntent(PendingIntent.getService(this, 0, Intent(CLOSE, null, this, javaClass), IMMUTABLE))
            .setOngoing(playing)
            .notification // build() needs Android 4.1.
    }

    /** Headphone and lock screen buttons. */
    class MediaButtons : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val key = intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return
            if (key.action != KeyEvent.ACTION_DOWN || key.repeatCount > 0) return
            val player = player(context)
            when (key.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK ->
                    if (player.playWhenReady) player.pause() else player.play()
                KeyEvent.KEYCODE_MEDIA_PLAY -> player.play()
                KeyEvent.KEYCODE_MEDIA_PAUSE -> player.pause()
                KeyEvent.KEYCODE_MEDIA_NEXT -> player.seekToNextMediaItem()
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> player.seekToPreviousMediaItem()
                else -> return
            }
            if (isOrderedBroadcast) abortBroadcast()
        }
    }

    /** The screen runs in this same process, so it can call straight in. */
    companion object {
        private const val ID = 1
        private const val CHANNEL = "playing"
        private val IMMUTABLE = if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        private const val PLAY_PAUSE = "com.localplayer.PLAY_PAUSE"
        private const val NEXT = "com.localplayer.NEXT"
        private const val PREVIOUS = "com.localplayer.PREVIOUS"
        private const val CLOSE = "com.localplayer.CLOSE"

        private var shared: Player? = null

        /** The one player, made on first use with the last queue brought back, paused. */
        fun player(context: Context): Player = shared ?: Player(context).also {
            shared = it
            Keeper(context.applicationContext, it)
        }

        /** The player, if it is already up. */
        val livePlayer: Player? get() = shared

        /** Shows edited names and covers in the queue. The music carries on. */
        fun update(songs: List<Song>) {
            val player = livePlayer ?: return
            val byId = songs.associateBy { it.id }
            for (i in 0 until player.mediaItemCount) {
                byId[player.getMediaItemAt(i).mediaId]?.let { player.replaceMediaItem(i, it.mediaItem) }
            }
        }

        private val timer = Handler(Looper.getMainLooper())
        private var sleepAt = 0L

        val sleepMinutesLeft: Int
            get() = if (sleepAt == 0L) 0 else ((sleepAt - SystemClock.uptimeMillis()) / 60_000 + 1).toInt()

        /** Pauses the music after [minutes]; 0 turns the timer off. */
        fun sleepAfter(minutes: Int) {
            timer.removeCallbacksAndMessages(null)
            sleepAt = if (minutes == 0) 0 else SystemClock.uptimeMillis() + minutes * 60_000L
            if (minutes > 0) timer.postAtTime({
                sleepAt = 0
                shared?.pause()
            }, sleepAt)
        }
    }

    /** Saves the queue as it changes, brings it back on start, and runs the service while there is music. */
    private class Keeper(private val context: Context, private val player: Player) : Player.Listener {
        private val saved = SavedQueue(context)
        private val disk = Executors.newSingleThreadExecutor()
        private val main = Handler(Looper.getMainLooper())

        init {
            player.shuffleModeEnabled = saved.state.getBoolean("shuffle", false)
            player.repeatMode = saved.state.getInt("repeat", Player.REPEAT_MODE_OFF)
            player.addListener(this)
            restore()
        }

        override fun onTimelineChanged(reason: Int) {
            val songs = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
            val order = player.shuffleOrder
            disk.execute {
                saved.songs = songs
                saved.order = order
            }
            saveState()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = saveState()
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = onTimelineChanged(0)
        override fun onRepeatModeChanged(repeatMode: Int) = saveState()

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            saveState()
            if (!playWhenReady) return
            val start = Intent(context, PlaybackService::class.java)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(start) else context.startService(start)
        }

        private fun saveState() {
            val edit = saved.state.edit()
                .putBoolean("shuffle", player.shuffleModeEnabled)
                .putInt("repeat", player.repeatMode)
            if (player.mediaItemCount > 0) {
                edit.putInt("index", player.currentMediaItemIndex).putLong("position", player.currentPosition)
            }
            edit.apply()
        }

        private fun restore() {
            val index = saved.state.getInt("index", 0)
            val position = saved.state.getLong("position", 0)
            disk.execute {
                val ids = saved.songs
                if (ids.isEmpty()) return@execute
                // Fails if music access was taken away; then there is nothing to restore.
                val songs = runCatching { loadAllSongs(context.contentResolver) }.getOrDefault(emptyList()).associateBy { it.id }
                val items = ids.mapNotNull { songs[it]?.mediaItem }
                val start = ids.take(index).count { it in songs }
                val sameSong = ids.getOrNull(index) in songs
                val order = saved.order.takeIf { it.size == items.size && it.sorted() == items.indices.toList() }
                main.post {
                    if (player.mediaItemCount > 0 || items.isEmpty()) return@post
                    player.setMediaItems(items, start.coerceAtMost(items.lastIndex), if (sameSong) position else 0)
                    if (order != null && player.shuffleModeEnabled) player.setShuffleOrder(QueueOrder(order))
                }
            }
        }
    }
}
