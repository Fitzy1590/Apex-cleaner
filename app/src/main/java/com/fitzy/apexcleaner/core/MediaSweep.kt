package com.fitzy.apexcleaner.core

import java.io.File

/** One kind of old media in one app or folder set, e.g. "WhatsApp Video". [folders] are relative to phone storage. */
data class SweepKind(val id: String, val label: String, val folders: List<String>, val minAgeDays: Int)

data class SweepGroup(val kind: SweepKind, val files: List<BigFile>) {
    val bytes: Long get() = files.sumOf { it.sizeBytes }
}

/** Old chat media (received only) and old screenshots and screen recordings. Listed first, deleted only after the owner confirms. */
object MediaSweep {
    private const val DAY = 86_400_000L

    private fun chat(app: String, pkg: String, base: String, type: String, legacy: String?) = SweepKind(
        "$app-$type", "$app $type",
        listOfNotNull("Android/media/$pkg/$base/Media/$base $type", legacy?.let { "$it/Media/$base $type" }), 60,
    )

    val chatKinds = listOf(
        chat("WhatsApp", "com.whatsapp", "WhatsApp", "Images", "WhatsApp"),
        chat("WhatsApp", "com.whatsapp", "WhatsApp", "Video", "WhatsApp"),
        chat("WhatsApp", "com.whatsapp", "WhatsApp", "Audio", "WhatsApp"),
        chat("WhatsApp", "com.whatsapp", "WhatsApp", "Voice Notes", "WhatsApp"),
        chat("WhatsApp Business", "com.whatsapp.w4b", "WhatsApp Business", "Images", null),
        chat("WhatsApp Business", "com.whatsapp.w4b", "WhatsApp Business", "Video", null),
        SweepKind("Telegram-Images", "Telegram Images", listOf("Android/media/org.telegram.messenger/Telegram/Telegram Images"), 60),
        SweepKind("Telegram-Video", "Telegram Video", listOf("Android/media/org.telegram.messenger/Telegram/Telegram Video"), 60),
    )

    val captureKinds = listOf(
        SweepKind("shots", "Screenshots", listOf("Pictures/Screenshots", "DCIM/Screenshots", "Pictures/Screenshot"), 30),
        SweepKind("recs", "Screen recordings", listOf("Movies/Screen recordings", "Movies/ScreenRecords", "DCIM/Screen recordings", "DCIM/ScreenRecorder", "Movies/Screenrecorder", "Pictures/Screenrecorder"), 30),
    )

    /** Files older than each kind's age, found only inside its own folders. Never follows links; skips sent, private and hidden folders. */
    fun scan(root: File, kinds: List<SweepKind>, now: Long): List<SweepGroup> = kinds.mapNotNull { k ->
        val cutoff = now - k.minAgeDays * DAY
        val found = ArrayList<BigFile>()
        for (rel in k.folders) {
            val stack = ArrayDeque<File>().apply { add(File(root, rel)) }
            while (stack.isNotEmpty()) {
                for (f in stack.removeLast().listFiles() ?: continue) {
                    if (java.nio.file.Files.isSymbolicLink(f.toPath())) continue
                    if (f.isDirectory) { stack.add(f); continue }
                    if (f.lastModified() in 1..cutoff && PathGuard.maySweepFile(f, root, k.folders)) found += BigFile(f.path, f.length(), f.lastModified())
                }
            }
        }
        if (found.isEmpty()) null else SweepGroup(k, found.sortedByDescending { it.sizeBytes })
    }

    /** Deletes the confirmed groups. Each file is re-checked: still inside its folders, still old enough, still allowed. */
    fun delete(root: File, groups: List<SweepGroup>, now: Long): Pair<Int, Long> {
        var n = 0; var bytes = 0L
        for (g in groups) {
            val cutoff = now - g.kind.minAgeDays * DAY
            for (b in g.files) {
                val f = File(b.path)
                val size = f.length()
                if (f.lastModified() in 1..cutoff && PathGuard.maySweepFile(f, root, g.kind.folders) && f.delete()) { n++; bytes += size }
            }
        }
        return n to bytes
    }
}
