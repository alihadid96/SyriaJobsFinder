package com.syriajobs.finder.work

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.syriajobs.finder.MainActivity
import com.syriajobs.finder.R
import com.syriajobs.finder.SyriaJobsApp
import com.syriajobs.finder.data.SyncResult
import com.syriajobs.finder.domain.Job
import com.syriajobs.finder.domain.Topics
import java.util.concurrent.TimeUnit

/** Background refresh of the job feed. Notifications are matched on the phone
 *  against topics stored locally: no account and no push token are needed. */
class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as SyriaJobsApp
        val repo = app.repo
        return when (val r = repo.sync()) {
            is SyncResult.Failed -> if (runAttemptCount < 2) Result.retry() else Result.success()
            SyncResult.Unchanged -> Result.success()
            is SyncResult.Updated -> {
                val st = repo.settings.current()
                if (st.notify && st.topics.isNotEmpty() && r.newIds.isNotEmpty()) {
                    val newSet = r.newIds.toSet()
                    val matched = repo.allJobs().filter { it.id in newSet && it.isOpen && Topics.matchesAny(it, st.topics) }
                    if (matched.isNotEmpty()) notify(applicationContext, matched, st.lang)
                }
                Result.success()
            }
        }
    }

    companion object {
        private const val NAME = "feed-sync"

        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        fun notify(ctx: Context, jobs: List<Job>, lang: String) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val ar = lang == "ar" || (lang == "system" && java.util.Locale.getDefault().language == "ar")
            val intent = Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                if (jobs.size == 1) putExtra(MainActivity.EXTRA_JOB, jobs[0].id)
            }
            val pi = PendingIntent.getActivity(ctx, 1, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val title = if (jobs.size == 1) jobs[0].f.title
            else if (ar) "${jobs.size} وظائف جديدة تناسب اهتماماتك" else "${jobs.size} new jobs match your topics"
            val lines = jobs.take(6).map { j -> listOfNotNull(j.f.title, j.f.org).joinToString(" · ") }
            val style = NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } }
            val n = NotificationCompat.Builder(ctx, SyriaJobsApp.CHANNEL_JOBS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(if (jobs.size == 1) (jobs[0].f.org ?: "") else lines.first())
                .setStyle(style)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            NotificationManagerCompat.from(ctx).notify(1001, n)
        }
    }
}
