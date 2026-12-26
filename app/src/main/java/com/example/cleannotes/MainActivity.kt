package com.example.cleannotes

import android.animation.ValueAnimator
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.example.cleannotes.data.reminders.ReminderScheduler
import com.example.cleannotes.presentation.navigation.NotesApp
import com.example.cleannotes.presentation.ui.settings.BiometricAction
import com.example.cleannotes.presentation.ui.settings.SettingsViewModel
import com.example.cleannotes.share.SharedContent
import com.example.cleannotes.update.AppUpdater
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
	private val settingsViewModel: SettingsViewModel by viewModels()
	private lateinit var biometricManager: BiometricManager
	private lateinit var biometricPrompt: BiometricPrompt
	private var biometricAvailabilityMessage by mutableStateOf<Int?>(null)
	private var notificationNoteId by mutableStateOf<Int?>(null)
	private var shared by mutableStateOf<SharedContent?>(null)
	/** The content of the current intent has been taken, so a recreated window must not offer it again. */
	private var sharedReceived = false

	@Inject lateinit var updater: AppUpdater

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		setIntent(intent)
		notificationNoteId = intent.getIntExtra("noteId", -1).takeIf { it > 0 }
		SharedContent.forwarded(intent)?.let {
			sharedReceived = false
			shared = it
		}
	}

	override fun onSaveInstanceState(outState: Bundle) {
		super.onSaveInstanceState(outState)
		outState.putBoolean("sharedReceived", sharedReceived)
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		val splash = installSplashScreen()
		super.onCreate(savedInstanceState)
		var contentReady = false
		splash.setKeepOnScreenCondition { !contentReady }
		splash.setOnExitAnimationListener { screen ->
			if (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())
				screen.remove()
			else
				screen.view
					.animate()
					.alpha(0f)
					.setDuration(180L)
					.withEndAction { screen.remove() }
					.start()
		}
		enableEdgeToEdge()
		biometricManager = BiometricManager.from(this)
		biometricPrompt = BiometricPrompt(
			this,
			ContextCompat.getMainExecutor(this),
			object : BiometricPrompt.AuthenticationCallback() {
				override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
					settingsViewModel.authenticationSucceeded()
				}

				override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
					val message = when (errorCode) {
						BiometricPrompt.ERROR_CANCELED,
						BiometricPrompt.ERROR_USER_CANCELED -> null
						else -> errString.toString()
					}
					settingsViewModel.authenticationFailed(message)
				}
			},
		)
		protectTaskPreview(settingsViewModel.uiState.value.biometricLockEnabled != false)
		lifecycleScope.launch {
			settingsViewModel.uiState.map { it.biometricLockEnabled != false }
				.distinctUntilChanged()
				.collect(::protectTaskPreview)
		}
		lifecycleScope.launch(Dispatchers.IO) {
			ReminderScheduler.restore(applicationContext)
		}
		notificationNoteId = intent.getIntExtra("noteId", -1).takeIf { it > 0 }
		sharedReceived = savedInstanceState?.getBoolean("sharedReceived") == true
		// Opening the app again from the recent ones repeats its first intent.
		if (!sharedReceived && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0)
			shared = SharedContent.forwarded(intent)
		setContent {
			NotesApp(
				settingsViewModel = settingsViewModel,
				notificationNoteId = notificationNoteId,
				onNotificationOpened = { notificationNoteId = null },
				onReady = { contentReady = true },
				biometricAvailabilityMessage = biometricAvailabilityMessage,
				updater = updater,
				shared = shared,
				onSharedReceived = {
					sharedReceived = true
					shared = null
				},
				onAuthenticate = ::authenticate,
			)
		}
	}

	override fun onStart() {
		settingsViewModel.onForeground(SystemClock.elapsedRealtime())
		super.onStart()
		updater.checkIfDue()
	}

	override fun onResume() {
		super.onResume()
		biometricAvailabilityMessage = when (biometricManager.canAuthenticate(BIOMETRIC_WEAK)) {
			BiometricManager.BIOMETRIC_SUCCESS -> null
			BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> R.string.biometric_enrollment_needed
			else -> R.string.biometric_unavailable
		}
	}

	override fun onStop() {
		if (!isChangingConfigurations) settingsViewModel.onBackground(SystemClock.elapsedRealtime())
		super.onStop()
	}

	private fun authenticate(action: BiometricAction) {
		if (supportFragmentManager.isStateSaved || !settingsViewModel.beginAuthentication(action)) return

		val authenticators = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
		val availability = biometricManager.canAuthenticate(authenticators)
		if (availability != BiometricManager.BIOMETRIC_SUCCESS) {
			val message = if (availability == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
				R.string.biometric_device_credential_needed
			} else {
				R.string.biometric_unavailable
			}
			settingsViewModel.authenticationFailed(getString(message))
			return
		}

		val title = when (action) {
			BiometricAction.UNLOCK -> R.string.biometric_unlock_title
			BiometricAction.ENABLE -> R.string.biometric_enable_title
			BiometricAction.DISABLE -> R.string.biometric_disable_title
		}
		biometricPrompt.authenticate(
			BiometricPrompt.PromptInfo.Builder()
				.setTitle(getString(title))
				.setAllowedAuthenticators(authenticators)
				.build(),
		)
	}

	private fun protectTaskPreview(protect: Boolean) {
		if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!protect)
		else if (protect) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
		else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
	}
}
