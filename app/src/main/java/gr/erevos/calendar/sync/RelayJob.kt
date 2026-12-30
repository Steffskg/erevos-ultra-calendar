package gr.erevos.calendar.sync

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import gr.erevos.calendar.Graph
import kotlin.concurrent.thread

/**
 * Every ~15 minutes, when there is a network, checks the relay even if the app is closed,
 * so changes made by family members far away arrive (and remind) without opening the app.
 */
class RelayJob : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        thread(isDaemon = true) {
            try {
                Graph.sync.relay.pollOnce()
            } catch (e: Exception) {
                // network down or server busy: next run will retry
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = true

    companion object {
        private const val JOB_ID = 4712

        fun schedule(ctx: Context, on: Boolean) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            try {
                if (!on) {
                    js.cancel(JOB_ID)
                    return
                }
                if (js.getPendingJob(JOB_ID) != null) return
                val info = JobInfo.Builder(JOB_ID, ComponentName(ctx, RelayJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(15 * 60 * 1000L)
                    .setPersisted(true)
                    .build()
                js.schedule(info)
            } catch (e: Exception) {
            }
        }
    }
}
