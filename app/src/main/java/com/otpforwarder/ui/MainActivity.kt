package com.otpforwarder.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var tab by remember { mutableIntStateOf(0) }
            Scaffold(topBar = {
                TabRow(selectedTabIndex = tab) {
                    Tab(tab == 0, { tab = 0 }, text = { Text("Setup") })
                    Tab(tab == 1, { tab = 1 }, text = { Text("Settings") })
                    Tab(tab == 2, { tab = 2 }, text = { Text("History") })
                }
            }) { padding ->
                when (tab) {
                    0 -> androidx.compose.foundation.layout.Box(Modifier.padding(padding)) { OnboardingScreen() }
                    1 -> androidx.compose.foundation.layout.Box(Modifier.padding(padding)) { SettingsScreen(vm) }
                    else -> androidx.compose.foundation.layout.Box(Modifier.padding(padding)) { HistoryScreen(vm) }
                }
            }
        }
    }
}
