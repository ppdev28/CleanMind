package com.example.cleannotes.ai.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.example.cleannotes.ai.domain.AIErrorKind
import com.example.cleannotes.ai.domain.AIException
import com.example.cleannotes.ai.domain.SecureStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * AES-256-GCM with a non-exportable Android Keystore key. Files live in `noBackupFilesDir`, which
 * Android excludes from cloud backup and device transfer.
 */
@Singleton
class KeystoreSecureStore @Inject constructor(@param:ApplicationContext private val context: Context) :
	SecureStore {
	private val mutex = Mutex()

	override suspend fun read(name: String): String? = access {
		val file = file(name)
		val bytes =
			try {
				file.readFully()
			} catch (error: FileNotFoundException) {
				if (file.baseFile.exists()) throw error
				return@access null
			}
		require(bytes.size > IV_BYTES)
		val cipher = Cipher.getInstance(TRANSFORMATION)
		cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
		// Binding the name stops one encrypted file from being swapped for another.
		cipher.updateAAD(name.encodeToByteArray())
		cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
	}

	override suspend fun write(name: String, value: String) = access {
		val cipher = Cipher.getInstance(TRANSFORMATION)
		cipher.init(Cipher.ENCRYPT_MODE, key())
		cipher.updateAAD(name.encodeToByteArray())
		val encrypted = cipher.iv + cipher.doFinal(value.encodeToByteArray())
		val file = file(name)
		val stream = file.startWrite()
		try {
			stream.write(encrypted)
			file.finishWrite(stream)
		} catch (error: Exception) {
			file.failWrite(stream)
			throw error
		}
	}

	override suspend fun delete(name: String) = access {
		val file = file(name)
		file.delete()
		check(!file.baseFile.exists())
	}

	private suspend fun <T> access(block: () -> T): T =
		withContext(Dispatchers.IO) {
			mutex.withLock {
				try {
					block()
				} catch (_: Exception) {
					throw AIException(AIErrorKind.STORAGE)
				}
			}
		}

	private fun file(name: String): AtomicFile {
		require(name.matches(Regex("[a-z0-9_]{1,64}")))
		return AtomicFile(File(context.noBackupFilesDir, name))
	}

	private fun key(): SecretKey {
		val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
		(store.getKey(ALIAS, null) as? SecretKey)?.let {
			return it
		}
		return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
			.apply {
				init(
					KeyGenParameterSpec.Builder(
							ALIAS,
							KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
						)
						.setBlockModes(KeyProperties.BLOCK_MODE_GCM)
						.setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
						.setKeySize(256)
						.build()
				)
			}
			.generateKey()
	}

	private companion object {
		const val PROVIDER = "AndroidKeyStore"
		const val ALIAS = "cleanmind_ai_v1"
		const val TRANSFORMATION = "AES/GCM/NoPadding"
		const val IV_BYTES = 12
	}
}
