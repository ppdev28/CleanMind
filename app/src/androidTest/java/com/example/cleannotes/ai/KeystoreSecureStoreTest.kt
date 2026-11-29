package com.example.cleannotes.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cleannotes.ai.data.KeystoreSecureStore
import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.domain.AIException
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** The real Android Keystore, on isolated file names so the app's own data is untouched. */
@RunWith(AndroidJUnit4::class)
class KeystoreSecureStoreTest {
	private val context = InstrumentationRegistry.getInstrumentation().targetContext
	private val store = KeystoreSecureStore(context)
	private val name = "test_ai_secret"
	private val other = "test_ai_other"

	@After
	fun cleanUp() = runBlocking {
		store.delete(name)
		store.delete(other)
	}

	private fun file(name: String) = File(context.noBackupFilesDir, name)

	@Test
	fun encryptsReadsAndDeletes() = runBlocking {
		assertNull(store.read(name))
		store.write(name, "clave-ficticia-123456789")
		assertFalse(file(name).readBytes().decodeToString().contains("clave-ficticia"))
		assertEquals("clave-ficticia-123456789", KeystoreSecureStore(context).read(name))
		store.write(name, "otra")
		assertEquals("otra", store.read(name))
		store.delete(name)
		assertNull(store.read(name))
		assertFalse(file(name).exists())
	}

	@Test
	fun rejectsTamperedOrSwappedFiles() = runBlocking {
		store.write(name, "secreto ficticio")
		file(name).copyTo(file(other), overwrite = true)
		assertStorageFailure { store.read(other) }
		val bytes = file(name).readBytes()
		bytes[bytes.lastIndex] = (bytes.last() + 1).toByte()
		file(name).writeBytes(bytes)
		assertStorageFailure { store.read(name) }
	}

	private suspend fun assertStorageFailure(block: suspend () -> Unit) {
		try {
			block()
			fail("Se esperaba un error de almacenamiento")
		} catch (error: AIException) {
			assertEquals(AIErrorKind.STORAGE, error.kind)
		}
	}
}
