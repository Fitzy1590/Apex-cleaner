package com.fitzy.apexcleaner.core

import java.io.File
import java.security.MessageDigest

/** Identical copies of one photo or video. The newest copy is kept; the rest are offered for deletion. */
data class DupGroup(val keep: BigFile, val extras: List<BigFile>) {
    val reclaimBytes: Long get() = extras.sumOf { it.sizeBytes }
}

/** Finds exact duplicate photos, videos and music on internal storage (not the SD card). Deletion goes through [LargestFiles.delete] and [PathGuard]. */
object Duplicates {
    private val mediaExt = setOf("jpg", "jpeg", "png", "webp", "heic", "gif", "mp4", "mkv", "mov", "3gp", "webm", "m4a", "mp3")
    const val MIN_BYTES = 1L shl 20

    fun find(root: File, minBytes: Long = MIN_BYTES, maxGroups: Int = 60): List<DupGroup> {
        val bySize = HashMap<Long, MutableList<File>>()
        val stack = ArrayDeque<File>().apply { add(root) }
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            for (f in dir.listFiles() ?: continue) {
                if (dir == root && f.name.equals("Android", true)) continue
                if (java.nio.file.Files.isSymbolicLink(f.toPath())) continue
                if (f.isDirectory) { stack.add(f); continue }
                if (f.extension.lowercase() !in mediaExt) continue
                val size = f.length()
                if (size >= minBytes && PathGuard.mayDeleteChosenFile(f, root)) bySize.getOrPut(size) { ArrayList() }.add(f)
            }
        }
        val out = ArrayList<DupGroup>()
        for ((size, files) in bySize) {
            if (files.size < 2) continue
            val byHead = files.groupBy { hash(it, 64 * 1024L) }
            for (sameHead in byHead.values) {
                if (sameHead.size < 2) continue
                for (same in sameHead.groupBy { hash(it, Long.MAX_VALUE) }.values) {
                    if (same.size < 2) continue
                    val sorted = same.map { BigFile(it.path, size, it.lastModified()) }
                        .sortedWith(compareByDescending<BigFile> { it.modifiedMs }.thenBy { it.path.length }.thenBy { it.path })
                    out += DupGroup(sorted.first(), sorted.drop(1))
                }
            }
        }
        return out.sortedByDescending { it.reclaimBytes }.take(maxGroups)
    }

    private fun hash(f: File, limit: Long): String = runCatching {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { ins ->
            val buf = ByteArray(64 * 1024); var left = limit
            while (left > 0) { val n = ins.read(buf, 0, minOf(buf.size.toLong(), left).toInt()); if (n < 0) break; md.update(buf, 0, n); left -= n }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrDefault("unreadable-" + f.path)
}
