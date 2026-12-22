package com.localplayer

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/** Play, pause, skip, shuffle, repeat and the position bar, as Media3's control view gave them. */
class Controls(context: Context, attrs: AttributeSet?) : FrameLayout(context, attrs) {
    private val playButton: View?
    private val pauseButton: View?
    private val next: View?
    private val previous: View?
    private val shuffle: ImageView?
    private val repeat: ImageView?
    private val bar: TimeBar?
    private val position: TextView?
    private val length: TextView?
    private var scrubbing = false

    var player: Player? = null
        set(value) {
            field?.removeListener(listener)
            field = value
            value?.addListener(listener)
            update()
        }

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.Controls)
        LayoutInflater.from(context).inflate(a.getResourceId(R.styleable.Controls_controller_layout_id, 0), this)
        val showShuffle = a.getBoolean(R.styleable.Controls_show_shuffle_button, false)
        a.recycle()
        playButton = findViewById(R.id.exo_play)
        pauseButton = findViewById(R.id.exo_pause)
        next = findViewById(R.id.exo_next)
        previous = findViewById(R.id.exo_prev)
        shuffle = findViewById<ImageView?>(R.id.exo_shuffle)?.also { it.show(showShuffle) }
        repeat = findViewById(R.id.exo_repeat_toggle)
        bar = findViewById<View?>(R.id.exo_progress) as TimeBar?
        position = findViewById(R.id.exo_position)
        length = findViewById(R.id.exo_duration)
        playButton?.setOnClickListener { player?.run { prepare(); play() } }
        pauseButton?.setOnClickListener { player?.pause() }
        next?.setOnClickListener { player?.seekToNextMediaItem() }
        previous?.setOnClickListener { player?.seekToPreviousMediaItem() }
        shuffle?.setOnClickListener { player?.run { shuffleModeEnabled = !shuffleModeEnabled } }
        repeat?.setOnClickListener { player?.run { repeatMode = (repeatMode + 1) % 3 } } // Off, one, all.
        bar?.addListener(object : TimeBar.OnScrubListener {
            override fun onScrubStart(timeBar: TimeBar, position: Long) {
                scrubbing = true
            }

            override fun onScrubMove(timeBar: TimeBar, position: Long) {
                this@Controls.position?.text = formatDuration(position)
            }

            override fun onScrubStop(timeBar: TimeBar, position: Long, canceled: Boolean) {
                scrubbing = false
                if (!canceled) player?.seekTo(position)
                tick()
            }
        })
    }

    fun show() {
        visibility = VISIBLE
        update()
    }

    fun hide() {
        visibility = GONE
        removeCallbacks(ticker)
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = update()
        override fun onTimelineChanged(reason: Int) = update()
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = update()
        override fun onRepeatModeChanged(repeatMode: Int) = update()
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = update()
        override fun onIsPlayingChanged(isPlaying: Boolean) = update()
    }

    private fun update() {
        val player = player
        val playing = player != null && player.playWhenReady && player.playbackState != Player.STATE_ENDED
        playButton?.show(!playing)
        pauseButton?.show(playing)
        val hasSong = player?.currentMediaItem != null
        enable(previous, hasSong)
        enable(next, player != null && player.nextMediaItemIndex != INDEX_UNSET)
        shuffle?.run {
            val on = player?.shuffleModeEnabled == true
            isActivated = on // Dial's keys turn red.
            setImageResource(if (on) R.drawable.exo_legacy_controls_shuffle_on else R.drawable.exo_legacy_controls_shuffle_off)
            contentDescription = context.getString(
                if (on) R.string.exo_controls_shuffle_on_description else R.string.exo_controls_shuffle_off_description
            )
        }
        repeat?.run {
            val (image, label) = when (player?.repeatMode) {
                Player.REPEAT_MODE_ONE -> R.drawable.exo_legacy_controls_repeat_one to R.string.exo_controls_repeat_one_description
                Player.REPEAT_MODE_ALL -> R.drawable.exo_legacy_controls_repeat_all to R.string.exo_controls_repeat_all_description
                else -> R.drawable.exo_legacy_controls_repeat_off to R.string.exo_controls_repeat_off_description
            }
            isActivated = player != null && player.repeatMode != Player.REPEAT_MODE_OFF
            setImageResource(image)
            contentDescription = context.getString(label)
        }
        tick()
    }

    private fun View.show(visible: Boolean) {
        visibility = if (visible) VISIBLE else GONE
    }

    private fun enable(view: View?, on: Boolean) {
        view ?: return
        view.isEnabled = on
        view.alpha = if (on) 1f else 0.33f
    }

    private val ticker = Runnable { tick() }

    /** Once a second while shown, which is enough for a clock in seconds. */
    private fun tick() {
        removeCallbacks(ticker)
        val player = player ?: return
        val duration = player.duration
        bar?.setDuration(duration)
        length?.text = formatDuration(duration.coerceAtLeast(0))
        if (!scrubbing) {
            bar?.setPosition(player.currentPosition)
            position?.text = formatDuration(player.currentPosition)
        }
        (bar as View?)?.isEnabled = duration > 0
        if (visibility == VISIBLE && windowToken != null) postDelayed(ticker, 1000)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        tick()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }
}
