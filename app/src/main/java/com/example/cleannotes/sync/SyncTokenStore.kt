package com.example.cleannotes.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Device-only storage for the Clean Mind Web Bearer sync token. */
interface SyncTokenStore {
	fun read(context: Context): String?
	fun write(context: Context, token: String)
	fun delete(context: Context)
}

/**
 * AES-256-GCM encryption backed by a non-exportable Android Keystore key (`cleanmind_sync_v1`).
 * Persists ciphertext atomically in `noBackupFilesDir/sync_bearer_token`, excluded from backups.
 */
class KeystoreSyncTokenStore : SyncTokenStore {
	private val lock = Any()

	override fun read(context: Context): String? = synchronized(lock) {
		val file = tokenFile(context)
		val bytes = try {
			file.readFully()
		} catch (e: FileNotFoundException) {
			if (file.baseFile.exists()) throw e
			return null
		}
		require(bytes.size > IV_BYTES) { "Token cifrado inválido." }
		val cipher = Cipher.getInstance(TRANSFORMATION)
		cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
		cipher.updateAAD(FILE_NAME.encodeToByteArray())
		cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
	}

	override fun write(context: Context, token: String) = synchronized(lock) {
		val cipher = Cipher.getInstance(TRANSFORMATION)
		cipher.init(Cipher.ENCRYPT_MODE, secretKey())
		cipher.updateAAD(FILE_NAME.encodeToByteArray())
		val encrypted = cipher.iv + cipher.doFinal(token.encodeToByteArray())
		val file = tokenFile(context)
		file.baseFile.parentFile?.mkdirs()
		val out = file.startWrite()
		try {
			out.write(encrypted)
			file.finishWrite(out)
		} catch (e: Exception) {
			file.failWrite(out)
			throw e
		}
	}

	override fun delete(context: Context) = synchronized(lock) {
		val file = tokenFile(context)
		file.delete()
		check(!file.baseFile.exists()) { "No se pudo eliminar el token de sincronización." }
	}

	private fun tokenFile(context: Context): AtomicFile =
		AtomicFile(File(context.noBackupFilesDir, FILE_NAME))

	private fun secretKey(): SecretKey {
		val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
		(store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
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

	internal companion object {
		const val PROVIDER = "AndroidKeyStore"
		const val ALIAS = "cleanmind_sync_v1"
		const val FILE_NAME = "sync_bearer_token"
		private const val TRANSFORMATION = "AES/GCM/NoPadding"
		private const val IV_BYTES = 12
		private const val TAG_BITS = 128
	}
}

/** In-memory test double used only under Robolectric where AndroidKeyStore is unavailable. */
internal class InMemorySyncTokenStore : SyncTokenStore {
	private val tokens = ConcurrentHashMap<String, String>()

	private fun key(context: Context): String = context.noBackupFilesDir.absolutePath

	override fun read(context: Context): String? = tokens[key(context)]

	override fun write(context: Context, token: String) {
		tokens[key(context)] = token
	}

	override fun delete(context: Context) {
		tokens.remove(key(context))
	}
}
