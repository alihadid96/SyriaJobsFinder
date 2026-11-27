package com.syriajobs.finder

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.syriajobs.finder.data.Repository
import com.syriajobs.finder.domain.Taxonomy
import com.syriajobs.finder.work.SyncWorker

class SyriaJobsApp : Application() {
    val taxonomy: Taxonomy by lazy {
        assets.open("taxonomy.json").bufferedReader(Charsets.UTF_8).use { Taxonomy.parse(it.readText()) }
    }
    val repo: Repository by lazy { Repository(this, taxonomy) }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_JOBS, "New jobs", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "New vacancies matching the topics you chose"
                }
            )
        }
        SyncWorker.schedule(this)
    }

    companion object {
        const val CHANNEL_JOBS = "new_jobs"
    }
}
