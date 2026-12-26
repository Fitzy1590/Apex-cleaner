package com.fitzy.apexcleaner.core

import java.io.File

/**
 * The single gatekeeper for every delete. Two layers:
 *  1. DENY: anything that looks like user data, logins or settings is never touched.
 *  2. ALLOW: only a short list of known-disposable file kinds may be deleted.
 */
object PathGuard {
    private val deniedSegments = setOf(
        "shared_prefs", "databases", "no_backup", "app_webview", "accounts",
        "keystore", "credentials", "cookies", "dcim", "pictures", "documents",
        "music", "movies", "whatsapp", "signal", "backups",
    )
    private val deniedNameParts = listOf(
        "token", "auth", "login", "session", "cookie", "credential", "password", "secret", "key",
    )
    private val deniedExtensions = setOf(
        "db", "sqlite", "sqlite3", "xml", "json", "preferences_pb", "pb", "jpg", "jpeg",
        "png", "mp4", "pdf", "doc", "docx", "zip", "kdbx", "bak", "crypt14", "crypt15",
    )
    private val cacheDirNames = setOf("cache", ".cache", "tmp", ".tmp", "temp", ".temp", "thumbnails", ".thumbnails", ".thumbcache", "lost.dir")
    private val protectedDataExtensions = setOf(
        "db", "sqlite", "sqlite3", "xml", "json", "preferences_pb", "pb", "kdbx", "bak", "crypt14", "crypt15",
    )
    private val disposableExtensions = setOf("tmp", "temp", "log", "apk", "thumb", "cache", "old")

    fun isDenied(file: File): Boolean {
        val path = file.path.lowercase().replace('\\', '/')
        val segments = path.split('/').filter { it.isNotEmpty() }
        if (segments.any { it in deniedSegments }) return true
        val name = file.name.lowercase()
        if (deniedNameParts.any { name.contains(it) }) return true
        if (file.extension.lowercase() in deniedExtensions) return true
        return false
    }

    /** An empty folder may be removed, but never a top-level one (Download, Alarms, Ringtones...) that apps expect to exist. */
    fun mayRemoveEmptyFolder(dir: File, root: File): Boolean = dir != root && dir.parentFile != root && !isDenied(dir)

    /** Files inside a directory the app itself owns as cache (cacheDir / code_cache). */
    fun mayDeleteInOwnCache(file: File): Boolean = !isDenied(file)

    /** Files found on shared storage: only clearly disposable kinds. */
    fun mayDeleteOnSharedStorage(file: File): Boolean {
        val path = file.path.lowercase().replace('\\', '/')
        if (path.contains("/android/data/") || path.contains("/android/obb/")) return false
        if (hasProtectedName(file)) return false
        // Thumbnail caches are rebuilt by the system, so they are safe even inside photo folders.
        if (path.contains("/.thumbnails/") || path.contains("/.thumbcache")) return true
        val segments = path.split('/').filter { it.isNotEmpty() }
        if (segments.any { it in deniedSegments }) return false
        // Anything inside a folder literally named cache/tmp/etc. is rebuildable, except settings-like files.
        if (segments.dropLast(1).any { it in cacheDirNames } && file.extension.lowercase() !in protectedDataExtensions) return true
        return file.extension.lowercase() in disposableExtensions
    }

    /**
     * Another app's cache folder reached through the Shizuku helper. Only files inside
     * Android/data/<app>/cache are eligible; settings-like, database and credential-like files are not.
     */
    fun mayDeleteInOtherAppCache(file: File): Boolean {
        val path = file.path.replace('\\', '/')
        val parts = path.substringAfter("/Android/data/", "").split('/')
        if (parts.size < 3 || parts[0].isEmpty() || parts[1] != "cache" || ".." in parts) return false
        val inside = parts.drop(2).map { it.lowercase() }
        if (inside.any { it in deniedSegments }) return false
        if (hasProtectedName(file)) return false
        return file.extension.lowercase() !in protectedDataExtensions
    }

    /**
     * A single file the owner picked by hand in "Largest files" and then confirmed. Only for internal storage [root].
     * Never inside Android/ (other apps' data), never app settings, databases, logins, keys or chat backups,
     * and never through a link that leads outside [root]. Photos, videos and downloads are allowed because the owner chose them.
     */
    fun mayDeleteChosenFile(file: File, root: File): Boolean {
        if (!file.isFile) return false
        val real = runCatching { file.canonicalFile }.getOrNull() ?: return false
        val base = runCatching { root.canonicalFile }.getOrNull() ?: return false
        if (real.path != file.absoluteFile.normalize().path) return false // a link or ".." trick
        if (!real.path.startsWith(base.path + File.separator)) return false
        val rel = real.path.removePrefix(base.path + File.separator).lowercase().replace('\\', '/')
        val segments = rel.split('/')
        if (segments.first() == "android") return false
        if (segments.any { it in chosenFileBlockedSegments }) return false
        val name = file.name.lowercase()
        if (deniedNameParts.any { name.contains(it) }) return false
        return file.extension.lowercase() !in protectedDataExtensions
    }

    /**
     * A file inside one of the named sweep folders (old chat media, old screenshots and recordings), listed by the app and
     * confirmed by the owner. Allows Android/media for chat apps only. Never sent items, private or hidden status folders,
     * databases, backups, chat-history or settings-like files, and never through links.
     */
    fun maySweepFile(file: File, root: File, folders: List<String>): Boolean {
        if (!file.isFile) return false
        val real = runCatching { file.canonicalFile }.getOrNull() ?: return false
        val base = runCatching { root.canonicalFile }.getOrNull() ?: return false
        if (real.path != file.absoluteFile.normalize().path) return false
        val inside = folders.any { f ->
            val dir = runCatching { File(base, f).canonicalFile }.getOrNull() ?: return@any false
            real.path.startsWith(dir.path + File.separator)
        }
        if (!inside) return false
        val segments = real.path.removePrefix(base.path + File.separator).lowercase().replace('\\', '/').split('/')
        if (segments.any { it in sweepBlockedSegments || it.startsWith(".") }) return false
        return file.extension.lowercase() !in protectedDataExtensions
    }

    private val sweepBlockedSegments = setOf("sent", "private", "databases", "backups", "shared_prefs")

    private val chosenFileBlockedSegments = setOf(
        "shared_prefs", "databases", "no_backup", "app_webview", "accounts", "keystore", "credentials", "cookies", "backups",
    )

    private fun hasProtectedName(file: File): Boolean {
        val name = file.name.lowercase()
        return deniedNameParts.any { name.contains(it) }
    }
}
