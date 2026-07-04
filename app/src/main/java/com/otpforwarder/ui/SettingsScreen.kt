package com.otpforwarder.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.otpforwarder.mail.SmtpConfig

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val existing = remember { vm.currentSmtp() }
    var host by remember { mutableStateOf(existing?.host ?: "") }
    var port by remember { mutableStateOf((existing?.port ?: 587).toString()) }
    var user by remember { mutableStateOf(existing?.username ?: "") }
    var pass by remember { mutableStateOf(existing?.password ?: "") }
    var from by remember { mutableStateOf(existing?.fromAddress ?: "") }
    var startTls by remember { mutableStateOf(existing?.useStartTls ?: true) }
    var ssl by remember { mutableStateOf(existing?.useSsl ?: false) }
    var recipient by remember { mutableStateOf(vm.currentRecipient()) }
    var keywords by remember { mutableStateOf(vm.currentKeywords().joinToString(", ")) }
    var status by remember { mutableStateOf("") }

    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
        OutlinedTextField(host, { host = it }, label = { Text("SMTP host") })
        OutlinedTextField(port, { port = it }, label = { Text("Port") })
        OutlinedTextField(user, { user = it }, label = { Text("Username") })
        OutlinedTextField(pass, { pass = it }, label = { Text("Password") })
        OutlinedTextField(from, { from = it }, label = { Text("From address") })
        OutlinedTextField(recipient, { recipient = it }, label = { Text("Recipient email") })
        OutlinedTextField(keywords, { keywords = it }, label = { Text("Keywords (comma-separated)") })
        Text("STARTTLS"); Switch(startTls, { startTls = it })
        Text("SSL"); Switch(ssl, { ssl = it })
        Button(onClick = {
            vm.saveSmtp(
                SmtpConfig(host, port.toIntOrNull() ?: 587, user, pass, from.ifBlank { user }, startTls, ssl),
                recipient,
            )
            vm.saveKeywords(keywords.split(",").map { it.trim() }.filter { it.isNotEmpty() })
            status = "Saved"
        }) { Text("Save") }
        Button(onClick = {
            vm.sendTestEmail { ok, err -> status = if (ok) "Test email sent" else "Failed: $err" }
        }) { Text("Send test email") }
        Text(status)
    }
}
