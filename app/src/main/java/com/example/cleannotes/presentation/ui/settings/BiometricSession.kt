package com.example.cleannotes.presentation.ui.settings

import com.example.cleannotes.model.BiometricLockDelay
import javax.inject.Inject
import javax.inject.Singleton

/** Keeps authentication in memory across Activity instances within the same process. */
@Singleton
class BiometricSession @Inject constructor() {
	var lockDelay = BiometricLockDelay.FIVE_MINUTES
	var isAuthenticated = false
		private set
	private var backgroundSinceMillis: Long? = null

	fun authenticate() {
		isAuthenticated = true
	}

	fun clear() {
		isAuthenticated = false
		backgroundSinceMillis = null
	}

	fun onBackground(elapsedMillis: Long) {
		if (isAuthenticated && backgroundSinceMillis == null) backgroundSinceMillis = elapsedMillis
	}

	fun onForeground(elapsedMillis: Long) {
		val since = backgroundSinceMillis ?: return
		backgroundSinceMillis = null
		if (elapsedMillis - since >= lockDelay.millis) clear()
	}
}
