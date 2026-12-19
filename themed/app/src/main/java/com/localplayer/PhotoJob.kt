package com.localplayer

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Fetches and refreshes artist photos in the background, whenever the internet is on. */
class PhotoJob : JobService() {
    /** Per job, as both share this service. */
    private val stopped = ConcurrentHashMap<Int, Boolean>()

    override fun onStartJob(params: JobParameters): Boolean {
        stopped[params.jobId] = false
        val stop = { stopped[params.jobId] == true }
        thread {
            while (!busy.compareAndSet(false, true)) { // Only one at a time, so Spotify sees no double load.
                if (stop()) return@thread
                Thread.sleep(500)
            }
            var again = false
            runCatching {
                val spotify = Spotify(getSharedPreferences("spotify", MODE_PRIVATE))
                val asked = refreshAsked(this)
                val since = maxOf(asked, System.currentTimeMillis() - 14 * DAY)
                if (spotify.loggedIn) {
                    val artists = Library(loadSongs(contentResolver)).artists.map { it.title }
                    if (ArtistPhotos.update(this, spotify, artists, since, stop) && refreshAsked(this) == asked) {
                        prefs(this).edit().remove(ASKED).apply()
                    }
                }
            }.onFailure {
                Log.w("PhotoJob", it)
                // Spotify asked for a pause: carry on after it. Network trouble retries soon.
                if (it is HttpError && it.code == 429) start(this, it.waitSeconds * 1000) else again = it is IOException
            }
            busy.set(false)
            jobFinished(params, again)
        }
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
        private val busy = AtomicBoolean()
        private const val ASKED = "photos_refresh"
        private const val DAY = 24 * 60 * 60 * 1000L
        private const val EVERY_DAY = 1
        private const val NOW = 2

        private fun prefs(context: Context) = context.getSharedPreferences("photos", Context.MODE_PRIVATE)

        private fun refreshAsked(context: Context) = prefs(context).getLong(ASKED, 0)

        /** Once a day: new artists, and any not checked for two weeks. Also a run now, to pick up one that gave up. */
        fun schedule(context: Context) {
            if (jobs(context).allPendingJobs.none { it.id == EVERY_DAY }) {
                jobs(context).schedule(job(context, EVERY_DAY).setPeriodic(DAY).setPersisted(true).build())
            }
            start(context)
        }

        /** The Refresh button: checks every artist again, carrying on across runs until done. */
        fun refresh(context: Context) {
            prefs(context).edit().putLong(ASKED, System.currentTimeMillis()).apply()
            start(context)
        }

        fun start(context: Context, after: Long = 0) {
            jobs(context).schedule(job(context, NOW).setMinimumLatency(after).build())
        }

        private fun jobs(context: Context) = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler

        private fun job(context: Context, id: Int) =
            JobInfo.Builder(id, ComponentName(context, PhotoJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(60_000, JobInfo.BACKOFF_POLICY_LINEAR)
    }
}
