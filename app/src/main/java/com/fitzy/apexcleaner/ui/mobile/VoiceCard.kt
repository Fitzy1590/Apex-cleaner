package com.fitzy.apexcleaner.ui.mobile

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.fitzy.apexcleaner.core.AppSettings
import com.fitzy.apexcleaner.ui.theme.ApexCard
import com.fitzy.apexcleaner.ui.theme.ApexSwitch
import com.fitzy.apexcleaner.ui.theme.Warn
import com.fitzy.apexcleaner.voice.VoiceTypingService

/** The voice typing switch: what it is set to, what is still missing, and how to fix that. */
class VoiceSetup(val on: Boolean, val missing: String?, val toggle: () -> Unit, val fix: () -> Unit)

@Composable
fun rememberVoiceSetup(): VoiceSetup {
    val c = LocalContext.current
    var on by remember { mutableStateOf(AppSettings.voiceTyping(c)) }
    var mic by remember { mutableStateOf(false) }
    var service by remember { mutableStateOf(false) }
    fun check() {
        mic = c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        service = VoiceTypingService.isEnabled(c)
    }
    fun openAccess() {
        runCatching { c.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        check()
        if (granted && !service) openAccess()
    }
    LifecycleResumeEffect(Unit) {
        check()
        onPauseOrDispose {}
    }
    val fix = {
        if (!mic) ask.launch(Manifest.permission.RECORD_AUDIO) else if (!service) openAccess()
    }
    val missing = when {
        !on -> null
        !mic -> "Needs the microphone permission."
        !service -> "Switch on Apex Voice Typing in Accessibility."
        else -> null
    }
    return VoiceSetup(on, missing, toggle = { on = !on; AppSettings.setVoiceTyping(c, on); if (on) fix() }, fix = { fix() })
}

@Composable
fun VoiceCard() {
    val v = rememberVoiceSetup()
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Voice typing", style = MaterialTheme.typography.titleMedium)
                    Text("Swipe in from the upper right edge, talk, then tap the blue button. Say \"comma\", \"full stop\" or \"new line\" for punctuation. Words go into your text box, or are copied.", style = MaterialTheme.typography.bodySmall)
                }
                ApexSwitch(checked = v.on, onCheckedChange = { v.toggle() })
            }
            v.missing?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Warn)
                TextButton(onClick = v.fix) { Text("Set up") }
            }
        }
    }
}
