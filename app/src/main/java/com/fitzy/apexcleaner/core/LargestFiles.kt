package com.fitzy.apexcleaner.core

import java.io.File
import java.util.PriorityQueue

data class BigFile(val path: String, val sizeBytes: Long, val modifiedMs: Long) {
    val name: String get() = path.substringAfterLast('/')
    val folder: String get() = path.substringBeforeLast('/')
}

/** Finds the biggest files on internal storage (never the SD card) and deletes the ones you pick, through [PathGuard]. */
object LargestFiles {
    const val DEFAULT_LIMIT = 40
    const val MIN_BYTES = 20L shl 20

    /** Walks [root] without following links. Skips Android/ (other apps' private data). Only lists files that [PathGuard] would let you delete. */
    fun scan(root: File, limit: Int = DEFAULT_LIMIT, minBytes: Long = MIN_BYTES): List<BigFile> {
        val heap = PriorityQueue<BigFile>(compareBy<BigFile> { it.sizeBytes }) // smallest on top, so it can be dropped first
        val stack = ArrayDeque<File>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            val kids = dir.listFiles() ?: continue
            for (f in kids) {
                val isTopAndroid = dir == root && f.name.equals("Android", true)
                if (isTopAndroid) continue
                if (java.nio.file.Files.isSymbolicLink(f.toPath())) continue
                if (f.isDirectory) { stack.add(f); continue }
                val size = f.length()
                if (size < minBytes) continue
                if (heap.size >= limit && size <= heap.peek().sizeBytes) continue
                if (!PathGuard.mayDeleteChosenFile(f, root)) continue
                heap.add(BigFile(f.path, size, f.lastModified()))
                if (heap.size > limit) heap.poll()
            }
        }
        return heap.sortedByDescending { it.sizeBytes }
    }

    /** Deletes the chosen files. Returns how many were removed and how many bytes that freed. Each file is re-checked by [PathGuard] first. */
    fun delete(root: File, chosen: List<BigFile>): Pair<Int, Long> {
        var n = 0; var bytes = 0L
        for (b in chosen) {
            val f = File(b.path)
            val size = f.length()
            if (PathGuard.mayDeleteChosenFile(f, root) && f.delete()) { n++; bytes += size }
        }
        return n to bytes
    }
}
