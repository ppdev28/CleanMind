package com.example.cleannotes.update

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppUpdaterTest {
	private val context: Context = RuntimeEnvironment.getApplication()
	private val server = MockWebServer()
	private val apk = ByteArray(200_000) { (it % 251).toByte() }
	private val file get() = File(context.cacheDir, "updates/CleanMind-9.0.0.apk")

	@Before
	fun start() {
		// Robolectric gives each test its own folders, but FileProvider remembers the first ones.
		androidx.core.content.FileProvider::class.java.declaredFields.first { java.util.Map::class.java.isAssignableFrom(it.type) }
			.apply { isAccessible = true }.let { (it.get(null) as MutableMap<*, *>).clear() }
		server.start()
		shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).apply {
			versionName = "1.8.0"
			versionCode = 13
		}
	}

	@After fun stop() = server.close()

	/** Runs everything in place, so each call has finished when it returns. */
	private fun updater() = AppUpdater(
		context, UpdateSource(server.url("/latest").toString(), server.url("/download/").toString()),
		CoroutineScope(Dispatchers.Unconfined),
	)

	private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

	private fun answer(tag: String = "v9.0.0", digest: String? = "sha256:${sha(apk)}", url: String = server.url("/download/x.apk").toString()) =
		server.enqueue(MockResponse(body = """{"tag_name":"$tag","draft":false,"body":"## Clean Mind 9.0.0\n\n- **Uno**\n- Dos",
			"assets":[{"name":"x.apk.sha256","size":3,"browser_download_url":"$url.sha256"},
			{"name":"x.apk","size":${apk.size},"digest":${digest?.let { "\"$it\"" }},"browser_download_url":"$url"}]}"""))

	private fun serve(bytes: ByteArray) = server.enqueue(MockResponse.Builder().body(Buffer().write(bytes)).build())

	private fun archive(name: String = context.packageName, code: Int = 14) {
		val info = PackageInfo().apply { packageName = name; versionCode = code }
		listOf(File(context.cacheDir, "updates/download.tmp"), file).forEach {
			shadowOf(context.packageManager).setPackageArchiveInfo(it.path, info)
		}
	}

	@Test
	fun versionsCompareByNumber() {
		assertTrue(isNewer("1.10.0", "1.9.9"))
		assertTrue(isNewer("2", "1.9.9"))
		assertFalse(isNewer("1.8.0", "1.8"))
		assertFalse(isNewer("1.7.9", "1.8.0"))
	}

	@Test
	fun findsDownloadsAndHandsOverANewVersion() {
		answer(); answer(); serve(apk); archive()
		val updater = updater()
		updater.check()
		val release = updater.state.value.release!!
		assertEquals("9.0.0", release.version)
		assertFalse(release.notes.contains("Clean Mind 9.0.0") || release.notes.contains("**"))
		assertTrue(release.notes.contains("Uno"))
		// It is remembered, and not asked for again for hours.
		assertEquals(release, updater().state.value.release)
		updater.checkIfDue()
		assertEquals(1, server.requestCount)
		updater.download()
		assertEquals(updater.state.value.toString(), UpdateStep.READY, updater.state.value.step)
		assertArrayEquals(apk, file.readBytes())
		updater.install(org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).get())
		val intent = shadowOf(context as Application).nextStartedActivity
		assertEquals("application/vnd.android.package-archive", intent.type)
		assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
	}

	@Test
	fun downloadsTheVersionPublishedNowNotTheOneFoundHoursAgo() {
		answer(digest = "sha256:" + "0".repeat(64)); answer(); serve(apk); archive()
		val updater = updater()
		updater.check(); updater.download()
		assertEquals(UpdateStep.READY, updater.state.value.step)
		assertEquals(sha(apk), updater().state.value.release!!.sha256)
	}

	@Test
	fun aDamagedDownloadIsNeverOffered() {
		answer(); answer(); serve(apk.copyOf().also { it[7] = 0 }); archive()
		val updater = updater()
		updater.check(); updater.download()
		assertEquals(UpdateStep.IDLE, updater.state.value.step)
		assertEquals("La descarga ha llegado dañada. Vuelve a intentarlo.", updater.state.value.error)
		assertEquals(0, File(context.cacheDir, "updates").listFiles()!!.size)
	}

	@Test
	fun anotherAppOrAnOlderBuildIsRefused() {
		for ((name, code) in listOf("other.app" to 14, context.packageName to 13)) {
			answer(); answer(); serve(apk); archive(name, code)
			val updater = updater()
			updater.check(); updater.download()
			assertEquals("El archivo publicado no es una versión más nueva de esta app.", updater.state.value.error)
			assertFalse(file.exists())
		}
	}

	@Test
	fun ignoresWhatItCannotTrust() {
		answer(tag = "v1.8.0"); answer(digest = null); answer(url = "https://example.com/x.apk"); answer(tag = "nightly")
		repeat(4) {
			val updater = updater()
			updater.check()
			assertNull(updater.state.value.release)
			assertNull(updater.state.value.error)
			assertTrue(updater.state.value.checkedAt > 0)
		}
	}

	@Test
	fun onlyARequestedCheckReportsAFailure() {
		server.enqueue(MockResponse(code = 500)); server.enqueue(MockResponse(code = 500))
		val updater = updater()
		updater.checkIfDue()
		assertNull(updater.state.value.error)
		updater.checkIfDue()
		assertEquals(1, server.requestCount)
		updater.check()
		assertTrue(updater.state.value.error!!.contains("500"))
	}

	@Test
	fun theCardStaysClosedForThatVersion() {
		answer()
		updater().apply { check(); dismissCard() }
		assertEquals("9.0.0", updater().state.value.dismissed)
	}
}
