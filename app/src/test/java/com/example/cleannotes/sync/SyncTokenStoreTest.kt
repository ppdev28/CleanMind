package com.example.cleannotes.sync

import android.app.Application
import android.content.Context
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class SyncTokenStoreTest {
	private val context get() = RuntimeEnvironment.getApplication()
	private val stateFile get() = File(context.noBackupFilesDir, "cleanmind-sync.json")

	@Before
	fun setUp() {
		SyncEngine.resetTokenStore()
		SyncEngine.tokenStore.delete(context)
		stateFile.delete()
	}

	@After
	fun tearDown() {
		SyncEngine.tokenStore.delete(context)
		SyncEngine.resetTokenStore()
		stateFile.delete()
	}

	@Test
	fun pairNowNeverWritesPlaintextTokenIntoSyncJson() = runBlocking {
		MockWebServer().use { server ->
			server.enqueue(
				MockResponse()
					.setResponseCode(200)
					.setBody("""{"token":"secret-bearer-xyz","deviceId":"dev-secure-1"}""")
			)
			val paired = SyncEngine.pairNow(context, server.url("/").toString(), "12345678", onPaired = {})
			assertTrue(paired)

			val json = JSONObject(stateFile.readText())
			assertFalse("cleanmind-sync.json must never contain plaintext token", json.has("token"))
			assertEquals("dev-secure-1", json.getString("deviceId"))
			assertEquals("secret-bearer-xyz", SyncEngine.tokenStore.read(context))
			assertEquals("secret-bearer-xyz", SyncEngine.linkedConfig(context)?.second)
		}
	}

	@Test
	fun lazyMigrationMovesLegacyPlaintextTokenToTokenStoreAndPreservesMetadata() {
		stateFile.parentFile?.mkdirs()
		stateFile.writeText(
			JSONObject()
				.put("token", "legacy-plaintext-tok")
				.put("urls", "http://100.64.0.10:8086")
				.put("deviceId", "dev-legacy-9")
				.put("bindings", JSONObject().put("1", JSONObject().put("serverId", 10).put("key", "k1")))
				.put("uploaded", JSONObject().put("images/a.jpg", "sha256"))
				.put("lastSync", 1767096000000L)
				.toString()
		)

		assertTrue(SyncEngine.configured(context))
		assertEquals("legacy-plaintext-tok", SyncEngine.tokenStore.read(context))
		assertEquals("http://100.64.0.10:8086" to "legacy-plaintext-tok", SyncEngine.linkedConfig(context))

		val migratedJson = JSONObject(stateFile.readText())
		assertFalse("Legacy token key must be stripped after verified migration", migratedJson.has("token"))
		assertEquals("http://100.64.0.10:8086", migratedJson.getString("urls"))
		assertEquals("dev-legacy-9", migratedJson.getString("deviceId"))
		assertEquals(10, migratedJson.getJSONObject("bindings").getJSONObject("1").getInt("serverId"))
		assertEquals("sha256", migratedJson.getJSONObject("uploaded").getString("images/a.jpg"))
		assertEquals(1767096000000L, migratedJson.getLong("lastSync"))
	}

	@Test
	fun failedReadBackVerificationDoesNotDeleteLegacyToken() {
		SyncEngine.tokenStore = object : SyncTokenStore {
			override fun read(context: Context): String? = null
			override fun write(context: Context, token: String) = Unit
			override fun delete(context: Context) = Unit
		}
		stateFile.parentFile?.mkdirs()
		stateFile.writeText(
			JSONObject()
				.put("token", "must-not-lose")
				.put("urls", "http://127.0.0.1:8086")
				.toString()
		)

		assertFalse(SyncEngine.configured(context))
		val stillThere = JSONObject(stateFile.readText())
		assertEquals("must-not-lose", stillThere.getString("token"))
	}

	@Test
	fun disconnectNowClearsTokenStoreAndStateFile() = runBlocking {
		SyncEngine.tokenStore.write(context, "tok-to-erase")
		stateFile.parentFile?.mkdirs()
		stateFile.writeText(JSONObject().put("urls", "http://127.0.0.1:8086").toString())

		SyncEngine.disconnectNow(context, onDisconnected = {})
		assertNull(SyncEngine.tokenStore.read(context))
		assertFalse(stateFile.exists())
		assertFalse(SyncEngine.configured(context))
	}
}
