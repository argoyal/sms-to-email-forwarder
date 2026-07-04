package com.otpforwarder.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder

class ForwarderService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    companion object { fun start(context: Context) {} }
}
