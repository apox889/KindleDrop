package com.kindledrop.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun SetupHelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Kindle + KOReader Setup",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StepItem(
                    number = "1",
                    title = "Connect to your phone's hotspot",
                    body = "Turn on your Android hotspot and connect your Kindle Wi-Fi to it."
                )
                StepItem(
                    number = "2",
                    title = "Enable KOReader's SSH server",
                    body = "In KOReader, open the top menu → Tools (wrench) → More tools → SSH server (or Network → SSH server on newer versions)."
                )
                StepItem(
                    number = "3",
                    title = "Allow passwordless login (or add a key)",
                    body = "For easiest hotspot transfers, toggle \"Login without password (danger)\" ON — only while using your private hotspot. Default port is 2222 and username is root."
                )
                StepItem(
                    number = "4",
                    title = "Find & send books",
                    body = "Tap \"Find Kindle\" on the home screen. Keep your Kindle awake until the transfer finishes; files are saved to /mnt/us/books (shown as the books folder on Kindle)."
                )
                StepItem(
                    number = "Tip",
                    title = "If connection is refused on Kindle",
                    body = "Some Kindle firmware firewalls block port 2222. If \"Find Kindle\" can't connect even with SSH ON, verify KOReader's SSH server isn't showing a startup error (newer Kindles may also need libcrypt.so.1 or an updated KOReader build)."
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Got it")
            }
        }
    )
}

@Composable
private fun StepItem(number: String, title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "$number. $title",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
