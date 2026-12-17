package com.localplayer

import android.app.PendingIntent
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executors

/** Keeps music playing in the background and remembers the queue between runs. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private lateinit var saved: SavedQueue
    private val disk = Executors.newSingleThreadExecutor()
    private val coverLoader by lazy { SmallCoverLoader(contentResolver) }
    private val notifier = Handler(Looper.getMainLooper())
    private var notifiedState: Pair<Boolean, Boolean>? = null
    private var newQueue = false

    override fun onCreate() {
        super.onCreate()
        val music = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(music, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(ACTION_SHOW_PLAYER, null, this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(SessionCallback())
            .setBitmapLoader(CacheBitmapLoader(coverLoader))
            .build()
        setMediaNotificationProvider(AlignedNotificationProvider(this))
        saved = SavedQueue(this)
        player.shuffleModeEnabled = saved.state.getBoolean("shuffle", false)
        player.repeatMode = saved.state.getInt("repeat", Player.REPEAT_MODE_OFF)
        player.addListener(listener)
        restoreQueue()
        running = this
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    /**
     * Each song change asks for about three updates while the cover is still sliding. This waits for
     * the last one; starting, stopping, playing and pausing still show at once.
     */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        notifier.removeCallbacksAndMessages(null)
        val state = startInForegroundRequired to player.playWhenReady
        if (state != notifiedState) {
            notifiedState = state
            super.onUpdateNotification(session, startInForegroundRequired)
        } else {
            notifier.postDelayed({ super.onUpdateNotification(session, startInForegroundRequired) }, 500)
        }
    }

    override fun onDestroy() {
        notifier.removeCallbacksAndMessages(null)
        running = null
        sleepAt = 0
        timer.removeCallbacksAndMessages(null)
        saveState()
        player.removeListener(listener)
        disk.shutdown()
        player.release()
        session.release()
        coverLoader.close()
        super.onDestroy()
    }

    private val listener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            if (newQueue) {
                newQueue = false
                return reshuffle() // This calls back here, which then saves.
            }
            val songs = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
            if (songs.isEmpty()) return
            val order = generateSequence(timeline.getFirstWindowIndex(true)) { index ->
                timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true).takeIf { it != C.INDEX_UNSET }
            }.toList()
            disk.execute {
                saved.songs = songs
                saved.order = order
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled) reshuffle()
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED
                )
            ) saveState()
        }
    }

    private fun reshuffle() {
        if (player.mediaItemCount > 0) {
            player.setShuffleOrder(QueueOrder.startingAt(player.currentMediaItemIndex, player.mediaItemCount))
        }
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

    /** Brings back the last queue, paused. It stays unprepared so no notification appears until play. */
    private fun restoreQueue() {
        val index = saved.state.getInt("index", 0)
        val position = saved.state.getLong("position", 0)
        val main = Handler(Looper.getMainLooper())
        disk.execute {
            val ids = saved.songs
            if (ids.isEmpty()) return@execute
            // Fails if music access was taken away; then there is nothing to restore.
            val songs = runCatching { loadSongs(contentResolver) }.getOrDefault(emptyList()).associateBy { it.id }
            val items = ids.mapNotNull { songs[it]?.mediaItem }
            val start = ids.take(index).count { it in songs }
            val sameSong = ids.getOrNull(index) in songs
            val order = saved.order.takeIf { it.size == items.size && it.sorted() == items.indices.toList() }
            main.post {
                if (running !== this || player.mediaItemCount > 0 || items.isEmpty()) return@post
                newQueue = order == null
                player.setMediaItems(items, start.coerceAtMost(items.lastIndex), if (sameSong) position else 0)
                if (order != null) player.setShuffleOrder(QueueOrder(order))
            }
        }
    }

    private inner class SessionCallback : MediaSession.Callback {
        /**
         * Without this, Media3 sends the whole queue to the system on every song change,
         * which froze a Galaxy J2 for over a second with 2,500 songs.
         */
        override fun onConnect(
            session: MediaSession, controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            if (!session.isMediaNotificationController(controller)) return super.onConnect(session, controller)
            val commands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                .remove(Player.COMMAND_GET_TIMELINE)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailablePlayerCommands(commands)
                .build()
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            newQueue = true
            return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        }
    }

    /** The screen runs in this same process, so it can call straight in. */
    companion object {
        private var running: PlaybackService? = null

        /** The player, if the service is already up. */
        val livePlayer: Player? get() = running?.player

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
                running?.player?.pause()
            }, sleepAt)
        }
    }
}
