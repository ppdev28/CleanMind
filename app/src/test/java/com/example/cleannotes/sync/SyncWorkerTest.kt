package com.example.cleannotes.sync

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SyncWorkerTest {
	private val context get() = RuntimeEnvironment.getApplication()
	private val stateFile get() = File(context.noBackupFilesDir, "cleanmind-sync.json")
	private val defaultRunner = SyncWorker.runner

	@Before
	fun setUp() {
		val config = Configuration.Builder()
			.setMinimumLoggingLevel(Log.DEBUG)
			.setExecutor(SynchronousExecutor())
			.build()
		WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
		SyncEngine.resetTokenStore()
		SyncEngine.tokenStore.delete(context)
		stateFile.delete()
	}

	@After
	fun tearDown() {
		SyncWorker.runner = defaultRunner
		SyncEngine.tokenStore.delete(context)
		SyncEngine.resetTokenStore()
		stateFile.delete()
	}

	@Test
	fun doWorkReturnsSuccessWhenSyncedAndRetryWhenOfflineOrError() = runBlocking {
		val worker = TestListenableWorkerBuilder<SyncWorker>(context).build()

		SyncWorker.runner = {
			SyncEngine.report(SyncPhase.SYNCED, "Sincronizado")
		}
		assertEquals(ListenableWorker.Result.success(), worker.doWork())

		SyncWorker.runner = {
			SyncEngine.report(SyncPhase.OFFLINE, "Sin conexión")
		}
		assertEquals(ListenableWorker.Result.retry(), worker.doWork())

		SyncWorker.runner = {
			throw java.io.IOException("Fallo transitorio")
		}
		assertEquals(ListenableWorker.Result.retry(), worker.doWork())
	}

	@Test
	fun schedulePeriodicSyncEnqueuesConnectedUniquePeriodicWork() {
		SyncEngine.schedulePeriodicSync(context)
		val infos = WorkManager.getInstance(context)
			.getWorkInfosForUniqueWork(SyncWorker.PERIODIC_WORK_NAME)
			.get()
		assertEquals(1, infos.size)
		assertEquals(WorkInfo.State.ENQUEUED, infos.single().state)
		assertEquals(NetworkType.CONNECTED, infos.single().constraints.requiredNetworkType)
	}

	@Test
	fun enqueuePendingSyncRequiresLinkAndEnqueuesConnectedOneTimeWork() {
		// Unlinked: nothing enqueued.
		SyncEngine.enqueuePendingSync(context)
		val before = WorkManager.getInstance(context)
			.getWorkInfosForUniqueWork(SyncWorker.OUTBOX_WORK_NAME)
			.get()
		assertTrue(before.isEmpty())

		// Linked: enqueues unique outbox work with CONNECTED constraint.
		SyncEngine.tokenStore.write(context, "tok-worker")
		stateFile.parentFile?.mkdirs()
		stateFile.writeText(JSONObject().put("urls", "http://127.0.0.1:8086").toString())

		SyncEngine.enqueuePendingSync(context)
		val after = WorkManager.getInstance(context)
			.getWorkInfosForUniqueWork(SyncWorker.OUTBOX_WORK_NAME)
			.get()
		assertEquals(1, after.size)
		assertEquals(WorkInfo.State.ENQUEUED, after.single().state)
		assertEquals(NetworkType.CONNECTED, after.single().constraints.requiredNetworkType)
	}
}
