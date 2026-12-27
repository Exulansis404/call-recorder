package io.github.exulansis404.callrecorder

import android.app.Application
import android.content.Context
import io.github.exulansis404.callrecorder.data.RecordingStore
import io.github.exulansis404.callrecorder.data.Settings

class App : Application() {

    lateinit var settings: Settings
        private set

    lateinit var store: RecordingStore
        private set

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        store = RecordingStore(this)
        store.recoverInterrupted()
        store.deleteOlderThan(settings.autoDeleteDays)
    }
}

val Context.app: App
    get() = applicationContext as App
