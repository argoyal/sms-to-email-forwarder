package com.otpforwarder.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Supplies the app's backing SharedPreferences. In production this is an
 * EncryptedSharedPreferences (Android Keystore-backed) so credentials are
 * encrypted at rest. Robolectric cannot instantiate the AndroidKeyStore, so
 * unit tests replace [factory] with a plain SharedPreferences.
 */
object SecurePrefs {
    private val default: (Context) -> SharedPreferences = ::encrypted
    var factory: (Context) -> SharedPreferences = default

    fun reset() { factory = default }

    fun of(context: Context): SharedPreferences = factory(context.applicationContext)

    private fun encrypted(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            "otp-forwarder-secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }
}
