package com.otpforwarder.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.otpforwarder.service.ForwarderService

@Composable
fun OnboardingScreen() {
    val context = LocalContext.current
    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {}

    Column(Modifier.padding(16.dp)) {
        Text("Manufacturer: ${Build.MANUFACTURER}. Some brands (Xiaomi, Oppo, OnePlus, Samsung) need Autostart enabled manually in system settings.")
        Button(onClick = {
            val perms = mutableListOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                perms += Manifest.permission.POST_NOTIFICATIONS
            }
            smsLauncher.launch(perms.toTypedArray())
        }) { Text("Grant SMS & notification permissions") }

        Button(onClick = {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            context.startActivity(intent)
        }) { Text("Disable battery optimization") }

        Button(onClick = { ForwarderService.start(context) }) { Text("Start forwarder") }
    }
}
