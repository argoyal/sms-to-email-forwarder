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
        // Best-effort: start the forwarder on launch if already configured. Guarded
        // because building the encrypted store touches the Android Keystore, which is
        // unavailable under Robolectric and can rarely be corrupt on-device; a failure
        // here must not crash launch — SmsReceiver still starts the service on the next OTP.
        runCatching {
            if (SettingsStore.create(this).isConfigured()) {
                ForwarderService.start(this)
            }
        }
    }
}
