package com.example.cleannotes.sync

import android.app.job.JobParameters
import android.app.job.JobService
import kotlinx.coroutines.*

class SyncJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work =
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    SyncEngine.run(applicationContext)
                } finally {
                    jobFinished(params, false)
                }
            }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }
}
