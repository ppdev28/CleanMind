package com.example.cleannotes

import android.app.Application
import android.os.Process
import com.example.cleannotes.data.samples.installDevelopmentContent
import com.example.cleannotes.sync.SyncEngine
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class NotesApplication : Application() {
	override fun onCreate() {
		super.onCreate()
		if (Process.myUid() != applicationInfo.uid) return
		installDevelopmentContent(this)
		SyncEngine.install(this)
		com.example.cleannotes.sync.SyncEngine.install(this)
	}
}
