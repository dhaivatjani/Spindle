package com.localplayer

import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.PowerManager
import android.provider.MediaStore
import android.util.Log

/** What the screen and notification show of a song. */
class MediaMetadata(val title: CharSequence?, val artist: CharSequence?, val artworkUri: Uri?)

/**
 * A song in the queue. [isQueued] marks one added by hand, so later ones line up behind it.
 * Its addresses are made only when needed: making 2,500 up front took an old phone a second.
 */
class MediaItem(val song: Song, val isQueued: Boolean = false) {
    val mediaId get() = song.id
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, song.storeId)
    val mediaMetadata get() = MediaMetadata(song.title, song.artist, song.artUri)
}

const val INDEX_UNSET = -1

/** The song [by] places from [index] in the play [order], going round if [wrap]; [INDEX_UNSET] past either end. */
fun stepInOrder(order: List<Int>, index: Int, by: Int, wrap: Boolean): Int {
    val at = order.indexOf(index)
    if (at < 0) return INDEX_UNSET
    return order.getOrNull(at + by) ?: if (wrap) order[(at + by).mod(order.size)] else INDEX_UNSET
}

/**
 * The queue and Android's own MediaPlayer, which works on every Android. Media3, which Spindle
 * uses elsewhere, needs Android 5. Its names are kept so the screens read the same.
 * Use it on the main thread.
 */
class Player(context: Context) {
    interface Listener {
        fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {}

        /** The queue itself changed: songs added, removed, moved or replaced. */
        fun onTimelineChanged(reason: Int) {}
        fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {}
        fun onRepeatModeChanged(repeatMode: Int) {}
        fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {}
        fun onIsPlayingChanged(isPlaying: Boolean) {}
        fun onPlayerError() {}
    }

    private val app = context.applicationContext
    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val listeners = LinkedHashSet<Listener>()
    private val items = ArrayList<MediaItem>()
    private var order = QueueOrder(emptyList())
    private var media: MediaPlayer? = null
    private var prepared = false
    private var startAt = 0L
    private var ducked = false
    private var lostFocus = false

    var currentMediaItemIndex = INDEX_UNSET
        private set
    var playWhenReady = false
        private set
    var playbackState = STATE_IDLE
        private set

    val mediaItemCount get() = items.size
    val currentMediaItem get() = items.getOrNull(currentMediaItemIndex)
    val isPlaying get() = playWhenReady && prepared && playbackState == STATE_READY
    fun getMediaItemAt(index: Int) = items[index]

    var shuffleModeEnabled = false
        set(value) {
            if (field == value) return
            field = value
            if (value) order = QueueOrder.startingAt(currentMediaItemIndex.coerceAtLeast(0), items.size)
            each { it.onShuffleModeEnabledChanged(value) }
        }

    var repeatMode = REPEAT_MODE_OFF
        set(value) {
            if (field == value) return
            field = value
            each { it.onRepeatModeChanged(value) }
        }

    val currentPosition: Long
        get() = if (prepared) media!!.currentPosition.toLong() else startAt

    /** Unknown until the song is prepared. */
    val duration: Long get() = if (prepared) media!!.duration.toLong() else -1

    val nextMediaItemIndex get() = nextIndex(currentMediaItemIndex, repeatMode, shuffleModeEnabled)
    val previousMediaItemIndex get() = previousIndex(currentMediaItemIndex, repeatMode, shuffleModeEnabled)

    /** "Repeat one" only replays at the end of a song; skipping still moves on, as in Media3. */
    fun nextIndex(index: Int, repeat: Int, shuffled: Boolean) =
        stepInOrder(if (shuffled) order.order else items.indices.toList(), index, 1, repeat == REPEAT_MODE_ALL)

    fun previousIndex(index: Int, repeat: Int, shuffled: Boolean) =
        stepInOrder(if (shuffled) order.order else items.indices.toList(), index, -1, repeat == REPEAT_MODE_ALL)

    /** The play order while shuffling, to be kept between runs. */
    val shuffleOrder get() = order.order

    fun setShuffleOrder(order: QueueOrder) {
        this.order = order
        each { it.onTimelineChanged(TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) }
    }

    fun addListener(listener: Listener) {
        listeners += listener
    }

    fun removeListener(listener: Listener) {
        listeners -= listener
    }

    private fun each(call: (Listener) -> Unit) = listeners.toList().forEach(call)

    // region The queue

    fun setMediaItems(songs: List<MediaItem>, index: Int, positionMs: Long) {
        items.clear()
        items += songs
        order = if (shuffleModeEnabled) QueueOrder.startingAt(index, songs.size) else QueueOrder(songs.indices.toList())
        each { it.onTimelineChanged(TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) }
        moveTo(index.coerceIn(0, songs.lastIndex), positionMs, MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
    }

    fun addMediaItem(index: Int, item: MediaItem) = addMediaItems(index, listOf(item))

    /** A whole album or playlist, in its own order, even while shuffling. */
    fun addMediaItems(index: Int, added: List<MediaItem>) {
        if (added.isEmpty()) return
        items.addAll(index, added)
        order = order.cloneAndInsert(index, added.size)
        if (index <= currentMediaItemIndex) currentMediaItemIndex += added.size
        each { it.onTimelineChanged(TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) }
    }

    fun removeMediaItem(index: Int) {
        if (index == currentMediaItemIndex) return // The screen never offers this.
        items.removeAt(index)
        order = order.cloneAndRemove(index, index + 1)
        if (index < currentMediaItemIndex) currentMediaItemIndex--
        each { it.onTimelineChanged(TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) }
    }

    fun moveMediaItem(from: Int, to: Int) {
        if (from == to) return
        items.add(to, items.removeAt(from))
        order = order.cloneAndMove(from, from + 1, to)
        currentMediaItemIndex = when (currentMediaItemIndex) {
            from -> to
            in (from + 1)..to -> currentMediaItemIndex - 1
            in to until from -> currentMediaItemIndex + 1
            else -> currentMediaItemIndex
        }
        each { it.onTimelineChanged(TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) }
    }

    /** For edited names and covers: the song keeps playing. */
    fun replaceMediaItem(index: Int, item: MediaItem) {
        items[index] = MediaItem(item.song, items[index].isQueued)
        each { it.onTimelineChanged(TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) }
    }

    // endregion
    // region Playing

    fun prepare() {
        if (media == null && currentMediaItem != null) open()
    }

    fun play() {
        if (currentMediaItem == null) return
        if (playbackState == STATE_ENDED) return seekTo(currentMediaItemIndex, 0).also { setPlaying(true) }
        setPlaying(true)
    }

    fun pause() = setPlaying(false)

    fun seekTo(positionMs: Long) {
        if (prepared) media!!.seekTo(positionMs.toInt()) else startAt = positionMs
    }

    fun seekTo(index: Int, positionMs: Long) = moveTo(index, positionMs, MEDIA_ITEM_TRANSITION_REASON_SEEK)

    fun seekToNextMediaItem() {
        val next = nextMediaItemIndex
        if (next != INDEX_UNSET) seekTo(next, 0)
    }

    /** Back to the start of the song, or to the one before when already near it. */
    fun seekToPreviousMediaItem() {
        val previous = previousMediaItemIndex
        if (currentPosition > 3000 || previous == INDEX_UNSET) seekTo(0) else seekTo(previous, 0)
    }

    private fun setPlaying(play: Boolean) {
        if (play && !askForFocus()) return
        if (play == playWhenReady) return
        playWhenReady = play
        if (play && media == null) open()
        else if (prepared) if (play) media!!.start() else media!!.pause()
        if (!play) audio.abandonAudioFocus(focus)
        each { it.onPlayWhenReadyChanged(play, 1) }
        each { it.onIsPlayingChanged(isPlaying) }
    }

    private fun moveTo(index: Int, positionMs: Long, reason: Int) {
        val changed = index != currentMediaItemIndex || reason == MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
        currentMediaItemIndex = index
        startAt = positionMs
        if (playbackState == STATE_ENDED) playbackState = STATE_READY
        if (media != null || playWhenReady) open()
        if (changed) each { it.onMediaItemTransition(currentMediaItem, reason) }
    }

    /** Starts loading the current song. Nothing plays until then, so the restored queue costs nothing. */
    private fun open() {
        release()
        val item = currentMediaItem ?: return
        val player = MediaPlayer()
        media = player
        player.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK)
        player.setAudioStreamType(AudioManager.STREAM_MUSIC)
        player.setOnPreparedListener {
            if (media !== it) return@setOnPreparedListener
            prepared = true
            playbackState = STATE_READY
            if (startAt > 0) it.seekTo(startAt.toInt())
            if (playWhenReady) it.start()
            each { listener -> listener.onIsPlayingChanged(isPlaying) }
        }
        player.setOnCompletionListener { if (media === it) finished() }
        player.setOnErrorListener { mp, what, extra ->
            if (media === mp) fail("$what $extra")
            true
        }
        try {
            player.setDataSource(app, item.uri)
            player.prepareAsync()
            playbackState = STATE_BUFFERING
        } catch (e: Exception) {
            fail(e.toString())
        }
    }

    /** Like Media3: stops, and the screen says the song cannot be played. */
    private fun fail(why: String) {
        Log.w("Player", "Cannot play ${currentMediaItem?.mediaId}: $why")
        release()
        playWhenReady = false
        each { it.onPlayerError() }
        each { it.onPlayWhenReadyChanged(false, 1) }
        each { it.onIsPlayingChanged(false) }
    }

    private fun finished() {
        if (repeatMode == REPEAT_MODE_ONE) return seekTo(0).also { media?.start() }
        val next = nextIndex(currentMediaItemIndex, repeatMode, shuffleModeEnabled)
        if (next != INDEX_UNSET) return moveTo(next, 0, MEDIA_ITEM_TRANSITION_REASON_AUTO)
        // The end of the queue: stays on the last song, ready to play it again.
        playWhenReady = false
        playbackState = STATE_ENDED
        audio.abandonAudioFocus(focus)
        each { it.onPlayWhenReadyChanged(false, 1) }
        each { it.onIsPlayingChanged(false) }
    }

    private fun release() {
        media?.release()
        media = null
        prepared = false
        playbackState = STATE_IDLE
    }

    // endregion
    // region Sharing the speaker

    private val focus = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                lostFocus = false
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (playWhenReady) {
                pause()
                lostFocus = true // A call: carries on after it.
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                ducked = true
                media?.setVolume(0.2f, 0.2f)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (ducked) media?.setVolume(1f, 1f)
                ducked = false
                if (lostFocus) play()
                lostFocus = false
            }
        }
    }

    private fun askForFocus() = audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) ==
        AudioManager.AUDIOFOCUS_REQUEST_GRANTED

    /** Headphones pulled out: pause before the music comes out of the speaker. */
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = pause()
    }

    init {
        app.registerReceiver(noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
    }

    fun releaseAll() {
        release()
        audio.abandonAudioFocus(focus)
        app.unregisterReceiver(noisy)
        listeners.clear()
    }

    // endregion

    companion object {
        const val STATE_IDLE = 1
        const val STATE_BUFFERING = 2
        const val STATE_READY = 3
        const val STATE_ENDED = 4
        const val REPEAT_MODE_OFF = 0
        const val REPEAT_MODE_ONE = 1
        const val REPEAT_MODE_ALL = 2
        const val MEDIA_ITEM_TRANSITION_REASON_REPEAT = 0
        const val MEDIA_ITEM_TRANSITION_REASON_AUTO = 1
        const val MEDIA_ITEM_TRANSITION_REASON_SEEK = 2
        const val MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED = 3
        const val TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED = 0
    }
}
