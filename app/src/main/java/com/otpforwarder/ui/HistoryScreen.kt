package com.otpforwarder.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun HistoryScreen(vm: AppViewModel) {
    val messages by vm.history.collectAsState(initial = emptyList())
    LazyColumn(Modifier.fillMaxWidth().padding(16.dp)) {
        items(messages) { m ->
            Column(Modifier.padding(vertical = 8.dp)) {
                Text("${m.status} — ${m.sender}")
                Text(m.body)
                if (m.lastError != null) Text("Error: ${m.lastError}")
            }
        }
    }
}
