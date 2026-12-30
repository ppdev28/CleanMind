package com.example.cleannotes.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException

/**
 * WorkManager worker replacing legacy JobScheduler (`SyncJob`).
 * Runs periodic and outbox-triggered sync with network constraint and exponential backoff.
 */
class SyncWorker(
	appContext: Context,
	params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

	override suspend fun doWork(): Result {
		return try {
			runner(applicationContext)
			if (SyncEngine.phase.value == SyncPhase.OFFLINE) Result.retry() else Result.success()
		} catch (e: CancellationException) {
			throw e
		} catch (_: Exception) {
			Result.retry()
		}
	}

	internal companion object {
		const val PERIODIC_WORK_NAME = "cleanmind_periodic_sync"
		const val OUTBOX_WORK_NAME = "cleanmind_outbox_sync"

		@Volatile
		internal var runner: suspend (Context) -> Unit = { context -> SyncEngine.run(context) }
	}
}
