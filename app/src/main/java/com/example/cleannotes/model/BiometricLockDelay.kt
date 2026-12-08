package com.example.cleannotes.model

enum class BiometricLockDelay(val minutes: Int) {
	FIVE_MINUTES(5),
	TEN_MINUTES(10),
	;

	val millis: Long get() = minutes * 60_000L
}
