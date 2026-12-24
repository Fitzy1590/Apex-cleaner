package com.fitzy.apexcleaner.ui.mobile

import com.fitzy.apexcleaner.ui.theme.ApexCard
import com.fitzy.apexcleaner.ui.theme.Blurb
import com.fitzy.apexcleaner.ui.theme.QuietButton
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.fitzy.apexcleaner.core.Backup

@Composable
fun BackupCard() {
    val c = LocalContext.current
    var message by remember { mutableStateOf("") }
    fun attempt(uri: Uri?, ok: String, failed: String, work: (Uri) -> Unit) {
        if (uri == null) return
        message = if (runCatching { work(uri) }.isSuccess) ok else failed
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        attempt(uri, "Backup saved.", "The backup could not be saved.") { u ->
            c.contentResolver.openOutputStream(u, "wt")!!.use { it.write(Backup.export(c).toByteArray()) }
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        attempt(uri, "Restored. Close Apex Cleaner fully and open it again.", "That file is not an Apex Cleaner backup.") { u ->
            Backup.restore(c, c.contentResolver.openInputStream(u)!!.use { it.readBytes().decodeToString() })
        }
    }
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Backup", style = MaterialTheme.typography.titleMedium)
            Blurb("Saves your settings, protected apps, website rules and quiet hours to a file. The quiet hours PIN is not saved.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuietButton(onClick = { runCatching { save.launch("apex-cleaner-backup.json") }.onFailure { message = "This device has no file screen." } }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Save backup") }
                QuietButton(onClick = { runCatching { load.launch(arrayOf("*/*")) }.onFailure { message = "This device has no file screen." } }, modifier = Modifier.heightIn(min = 44.dp)) { Text("Restore backup") }
            }
            if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall)
        }
    }
}
