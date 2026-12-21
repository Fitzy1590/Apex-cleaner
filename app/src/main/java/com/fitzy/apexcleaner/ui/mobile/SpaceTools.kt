package com.fitzy.apexcleaner.ui.mobile

import com.fitzy.apexcleaner.ui.theme.ApexCard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fitzy.apexcleaner.core.BigFile
import com.fitzy.apexcleaner.core.DupGroup
import com.fitzy.apexcleaner.core.Duplicates
import com.fitzy.apexcleaner.core.LargestFiles
import com.fitzy.apexcleaner.core.MediaSweep
import com.fitzy.apexcleaner.core.SweepGroup
import com.fitzy.apexcleaner.core.SweepKind
import com.fitzy.apexcleaner.core.formatBytes
import com.fitzy.apexcleaner.ui.theme.Bad
import com.fitzy.apexcleaner.ui.theme.NumberFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shared confirm dialog: says how much goes, that it is permanent, and names a few files. */
@Composable
private fun ConfirmDelete(count: Int, bytes: Long, names: List<String>, onYes: () -> Unit, onNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo,
        title = { Text("Delete $count file(s)?") },
        text = { Text("This frees ${formatBytes(bytes)} and cannot be undone. Files are removed for good, not moved to a bin.\n\n" + names.take(5).joinToString("\n") + if (names.size > 5) "\nand ${names.size - 5} more" else "") },
        confirmButton = { Button(onClick = onYes, colors = ButtonDefaults.buttonColors(containerColor = Bad), modifier = Modifier.heightIn(min = 44.dp)) { Text("Delete") } },
        dismissButton = { OutlinedButton(onClick = onNo, modifier = Modifier.heightIn(min = 44.dp)) { Text("Keep them") } },
    )
}

@Composable
private fun PickRow(checked: Boolean, title: String, sub: String, size: Long, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onToggle() }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(sub, style = MaterialTheme.typography.bodySmall)
        }
        Text(formatBytes(size), fontFamily = NumberFont, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Exact duplicate photos, videos and music. The newest copy of each is always kept. */
@Composable
fun DuplicatesCard(filesAccess: Boolean, onGrantFiles: () -> Unit) {
    val scope = rememberCoroutineScope()
    val root = remember { android.os.Environment.getExternalStorageDirectory() }
    var groups by remember { mutableStateOf<List<DupGroup>?>(null) }
    var picked by remember { mutableStateOf(setOf<Int>()) }
    var working by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val chosen: List<BigFile> = groups.orEmpty().filterIndexed { i, _ -> i in picked }.flatMap { it.extras }
    if (confirm) ConfirmDelete(chosen.size, chosen.sumOf { it.sizeBytes }, chosen.map { it.name }, onYes = {
        confirm = false; working = true
        scope.launch(Dispatchers.Main) {
            val (n, bytes) = withContext(Dispatchers.IO) { LargestFiles.delete(root, chosen) }
            note = "Deleted $n extra cop${if (n == 1) "y" else "ies"}, freed ${formatBytes(bytes)}."
            groups = withContext(Dispatchers.IO) { Duplicates.find(root) }; picked = emptySet(); working = false
        }
    }, onNo = { confirm = false })
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Duplicate photos and videos", style = MaterialTheme.typography.titleMedium)
            Text("Exact copies only, in your phone's own storage. The newest copy of each is always kept. Nothing is deleted until you confirm.", style = MaterialTheme.typography.bodySmall)
            if (!filesAccess) Button(onClick = onGrantFiles, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Allow file access to scan") }
            else {
                Button(onClick = {
                    working = true; note = ""
                    scope.launch(Dispatchers.Main) { groups = withContext(Dispatchers.IO) { Duplicates.find(root) }; picked = groups.orEmpty().indices.toSet(); working = false }
                }, enabled = !working, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text(if (working) "Working. This can take a minute…" else if (groups == null) "Find duplicates" else "Scan again") }
                val g = groups
                if (g != null && g.isEmpty()) Text("No duplicates found.")
                g?.forEachIndexed { i, d ->
                    PickRow(i in picked, "${d.keep.name} (${d.extras.size + 1} copies)", "Keeps the newest in ${d.keep.folder.removePrefix(root.path).ifEmpty { "/" }}", d.reclaimBytes) { picked = if (i in picked) picked - i else picked + i }
                }
                if (chosen.isNotEmpty()) Button(onClick = { confirm = true }, enabled = !working, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Delete ${chosen.size} extra copies (${formatBytes(chosen.sumOf { it.sizeBytes })})") }
            }
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Old chat media (received only) or old screenshots and recordings, grouped so you tick what goes. */
@Composable
fun SweepCard(title: String, intro: String, kinds: List<SweepKind>, filesAccess: Boolean, onGrantFiles: () -> Unit) {
    val scope = rememberCoroutineScope()
    val root = remember { android.os.Environment.getExternalStorageDirectory() }
    var groups by remember { mutableStateOf<List<SweepGroup>?>(null) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var working by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val chosen = groups.orEmpty().filter { it.kind.id in picked }
    val files = chosen.flatMap { it.files }
    if (confirm) ConfirmDelete(files.size, files.sumOf { it.sizeBytes }, chosen.map { it.kind.label + " (" + it.files.size + ")" }, onYes = {
        confirm = false; working = true
        scope.launch(Dispatchers.Main) {
            val (n, bytes) = withContext(Dispatchers.IO) { MediaSweep.delete(root, chosen, System.currentTimeMillis()) }
            note = "Deleted $n file(s), freed ${formatBytes(bytes)}."
            groups = withContext(Dispatchers.IO) { MediaSweep.scan(root, kinds, System.currentTimeMillis()) }; picked = emptySet(); working = false
        }
    }, onNo = { confirm = false })
    ApexCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(intro, style = MaterialTheme.typography.bodySmall)
            if (!filesAccess) Button(onClick = onGrantFiles, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Allow file access to scan") }
            else {
                Button(onClick = {
                    working = true; note = ""
                    scope.launch(Dispatchers.Main) { groups = withContext(Dispatchers.IO) { MediaSweep.scan(root, kinds, System.currentTimeMillis()) }; picked = emptySet(); working = false }
                }, enabled = !working, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text(if (working) "Working…" else if (groups == null) "Scan" else "Scan again") }
                val g = groups
                if (g != null && g.isEmpty()) Text("Nothing old enough to clean.")
                g?.forEach { grp ->
                    val id = grp.kind.id
                    PickRow(id in picked, grp.kind.label, "${grp.files.size} files older than ${grp.kind.minAgeDays} days", grp.bytes) { picked = if (id in picked) picked - id else picked + id }
                }
                if (files.isNotEmpty()) Button(onClick = { confirm = true }, enabled = !working, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) { Text("Delete selected (${formatBytes(files.sumOf { it.sizeBytes })})") }
            }
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}
