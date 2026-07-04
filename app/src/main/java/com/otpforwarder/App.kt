package com.otpforwarder

import android.app.Application
import com.otpforwarder.service.ForwarderService
import com.otpforwarder.settings.SettingsStore

class App : Application() {
    // WorkManager uses its default androidx.startup initializer; ForwardWorker's
    // production sender is supplied by its constructor default, so no custom
    // WorkerFactory/Configuration is required.
    override fun onCreate() {
        super.onCreate()
        if (SettingsStore.create(this).isConfigured()) {
            ForwarderService.start(this)
        }
    }
}
