package io.github.exulansis404.callrecorder

import android.app.Application
import android.content.Context
import io.github.exulansis404.callrecorder.account.Account
import io.github.exulansis404.callrecorder.data.RecordingStore
import io.github.exulansis404.callrecorder.data.Settings

class App : Application() {

    lateinit var settings: Settings
        private set

    lateinit var store: RecordingStore
        private set

    lateinit var account: Account
        private set

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        store = RecordingStore(this)
        account = Account(this)
        store.recoverInterrupted()
        store.deleteOlderThan(settings.autoDeleteDays)
        // Start accessibility-free recording if the user has turned it on and has root/Shizuku.
        runCatching { CallWatchService.sync(this) }
    }
}

val Context.app: App
    get() = applicationContext as App
