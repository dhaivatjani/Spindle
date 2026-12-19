package com.localplayer

import android.annotation.TargetApi
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Fetches and refreshes artist photos in the background, whenever the internet is on: through
 * Android's job scheduler from Android 5, through a daily alarm and [PhotoService] before it.
 * Lives apart from [PhotoJob], whose base class Android 4 does not have.
 */
object PhotoWork {
    private val busy = AtomicBoolean()
    private const val ASKED = "photos_refresh"
    private const val DAY = 24 * 60 * 60 * 1000L
    const val EVERY_DAY = 1
    const val NOW = 2

    private fun prefs(context: Context) = context.getSharedPreferences("photos", Context.MODE_PRIVATE)

    private fun refreshAsked(context: Context) = prefs(context).getLong(ASKED, 0)

    /** Once a day: new artists, and any not checked for two weeks. Also a run now, to pick up one that gave up. */
    fun schedule(context: Context) {
        if (Build.VERSION.SDK_INT >= 21) PhotoJob.schedule(context)
        else (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).setInexactRepeating(
            AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_DAY,
            AlarmManager.INTERVAL_DAY, PhotoService.intent(context)
        )
        start(context)
    }

    /** The Refresh button: checks every artist again, carrying on across runs until done. */
    fun refresh(context: Context) {
        prefs(context).edit().putLong(ASKED, System.currentTimeMillis()).apply()
        start(context)
    }

    fun start(context: Context, after: Long = 0) {
        if (Build.VERSION.SDK_INT >= 21) PhotoJob.start(context, after)
        else if (after > 0) (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
            .set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + after, PhotoService.intent(context))
        else context.startService(Intent(context, PhotoService::class.java))
    }

    /**
     * One run; false if another is already going. Throws what Spotify or the network threw, after
     * arranging the wait Spotify asked for. Returns whether to try again soon.
     */
    fun run(context: Context, stop: () -> Boolean): Boolean {
        while (!busy.compareAndSet(false, true)) { // Only one at a time, so Spotify sees no double load.
            if (stop()) return false
            Thread.sleep(500)
        }
        try {
            val spotify = Spotify(context.getSharedPreferences("spotify", Context.MODE_PRIVATE))
            val asked = refreshAsked(context)
            val since = maxOf(asked, System.currentTimeMillis() - 14 * DAY)
            if (spotify.loggedIn) {
                val artists = Library(loadSongs(context.contentResolver)).artists.map { it.title }
                if (ArtistPhotos.update(context, spotify, artists, since, stop) && refreshAsked(context) == asked) {
                    prefs(context).edit().remove(ASKED).apply()
                }
            }
            return false
        } catch (e: Exception) {
            Log.w("PhotoWork", e)
            // Spotify asked for a pause: carry on after it. Network trouble retries soon.
            if (e is HttpError && e.code == 429) start(context, e.waitSeconds * 1000) else return e is IOException
            return false
        } finally {
            busy.set(false)
        }
    }
}

/** Before Android 5: a run when the alarm or the app asks, if the internet is on. Android 4 lets it run to the end. */
class PhotoService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        @Suppress("DEPRECATION") // The replacement needs Android 6.
        val online = (getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager).activeNetworkInfo?.isConnected == true
        if (!online) {
            stopSelf(startId) // The next alarm or app start tries again.
            return START_NOT_STICKY
        }
        val awake = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "spindle:photos")
        awake.acquire(60 * 60 * 1000L)
        thread {
            if (PhotoWork.run(this) { false }) PhotoWork.start(this, 5 * 60 * 1000L)
            awake.release()
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    companion object {
        fun intent(context: Context): PendingIntent = PendingIntent.getService(
            context, 0, Intent(context, PhotoService::class.java),
            if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        )
    }
}

/** From Android 5. */
@TargetApi(21)
class PhotoJob : JobService() {
    /** Per job, as both share this service. */
    private val stopped = ConcurrentHashMap<Int, Boolean>()

    override fun onStartJob(params: JobParameters): Boolean {
        stopped[params.jobId] = false
        thread { jobFinished(params, PhotoWork.run(this) { stopped[params.jobId] == true }) }
        return true
    }

    /**
     * Android stopped it, for time (a minute on old phones) or the internet. A new job carries on at once:
     * asking Android to retry would wait longer each time.
     */
    override fun onStopJob(params: JobParameters): Boolean {
        stopped[params.jobId] = true
        start(this)
        return false
    }

    companion object {
        private const val DAY = 24 * 60 * 60 * 1000L

        fun schedule(context: Context) {
            if (jobs(context).allPendingJobs.none { it.id == PhotoWork.EVERY_DAY }) {
                jobs(context).schedule(job(context, PhotoWork.EVERY_DAY).setPeriodic(DAY).setPersisted(true).build())
            }
        }

        fun start(context: Context, after: Long = 0) {
            jobs(context).schedule(job(context, PhotoWork.NOW).setMinimumLatency(after).build())
        }

        private fun jobs(context: Context) = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler

        private fun job(context: Context, id: Int) =
            JobInfo.Builder(id, ComponentName(context, PhotoJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(60_000, JobInfo.BACKOFF_POLICY_LINEAR)
    }
}
