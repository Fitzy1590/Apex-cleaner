package com.fitzy.apexcleaner.core

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PathGuardTest {
    @Test fun neverTouchesAppData() {
        assertFalse(PathGuard.mayDeleteInOwnCache(File("/data/data/x/shared_prefs/a.xml")))
        assertFalse(PathGuard.mayDeleteInOwnCache(File("/data/data/x/databases/main.db")))
        assertFalse(PathGuard.mayDeleteInOwnCache(File("/data/data/x/cache/auth_token.tmp")))
        assertFalse(PathGuard.mayDeleteInOwnCache(File("/data/data/x/cache/login.json")))
    }

    @Test fun allowsPlainCacheFiles() {
        assertTrue(PathGuard.mayDeleteInOwnCache(File("/data/data/x/cache/img_123.tmp")))
    }

    @Test fun sharedStorageOnlyDisposable() {
        assertTrue(PathGuard.mayDeleteOnSharedStorage(File("/sdcard/Download/old_installer.apk")))
        assertTrue(PathGuard.mayDeleteOnSharedStorage(File("/sdcard/DCIM/.thumbnails/12345")))
        assertTrue(PathGuard.mayDeleteOnSharedStorage(File("/sdcard/app/debug.log")))
        assertFalse(PathGuard.mayDeleteOnSharedStorage(File("/sdcard/DCIM/photo.jpg")))
        assertFalse(PathGuard.mayDeleteOnSharedStorage(File("/sdcard/Android/data/com.a/cache/x.tmp")))
        assertFalse(PathGuard.mayDeleteOnSharedStorage(File("/sdcard/Documents/notes.pdf")))
        assertFalse(PathGuard.mayDeleteOnSharedStorage(File("/sdcard/Backups/export.db")))
    }

    @Test fun emptyTopLevelFoldersAreKept() {
        val root = File("/sdcard")
        assertFalse(PathGuard.mayRemoveEmptyFolder(File("/sdcard/Alarms"), root))
        assertFalse(PathGuard.mayRemoveEmptyFolder(File("/sdcard/Download"), root))
        assertTrue(PathGuard.mayRemoveEmptyFolder(File("/sdcard/Download/leftover"), root))
    }

    @Test fun hiddenCacheFolders() {
        assertTrue(PathGuard.mayDeleteOnSharedStorage(File("/sdcard/SomeApp/cache/img.bin")))
        assertTrue(PathGuard.mayDeleteOnSharedStorage(File("/sdcard/.cache/x.dat")))
        assertFalse(PathGuard.mayDeleteOnSharedStorage(File("/sdcard/SomeApp/cache/data.db")))
        assertFalse(PathGuard.mayDeleteOnSharedStorage(File("/sdcard/SomeApp/files/img.bin")))
        assertFalse(PathGuard.mayDeleteOnSharedStorage(File("/sdcard/Documents/cache/a.txt")))
    }
}

class OtherAppCacheGuardTest {
    @Test fun allowsOnlyCacheFolderFiles() {
        assertTrue(PathGuard.mayDeleteInOtherAppCache(File("/storage/emulated/0/Android/data/com.a/cache/img/1.png")))
        assertTrue(PathGuard.mayDeleteInOtherAppCache(File("/storage/emulated/0/Android/data/com.a/cache/x.tmp")))
        assertFalse(PathGuard.mayDeleteInOtherAppCache(File("/storage/emulated/0/Android/data/com.a/files/save.dat")))
        assertFalse(PathGuard.mayDeleteInOtherAppCache(File("/storage/emulated/0/Android/data/com.a/cache/../files/x.tmp")))
        assertFalse(PathGuard.mayDeleteInOtherAppCache(File("/storage/emulated/0/Android/data/com.a/cache/main.db")))
        assertFalse(PathGuard.mayDeleteInOtherAppCache(File("/storage/emulated/0/Android/data/com.a/cache/settings.json")))
        assertFalse(PathGuard.mayDeleteInOtherAppCache(File("/storage/emulated/0/Android/data/com.a/cache/auth_token")))
        assertFalse(PathGuard.mayDeleteInOtherAppCache(File("/storage/emulated/0/Android/data/com.a/cache/databases/x.tmp")))
        assertFalse(PathGuard.mayDeleteInOtherAppCache(File("/storage/emulated/0/DCIM/cache/x.tmp")))
    }

    @Test fun helperRefusesPathsOutsideCache() {
        assertTrue(ShellFileService.isCacheFile("/storage/emulated/0/Android/data/com.a/cache/x.tmp"))
        assertFalse(ShellFileService.isCacheFile("/storage/emulated/0/Android/data/com.a/files/x.tmp"))
        assertFalse(ShellFileService.isCacheFile("/storage/emulated/0/Android/data/com.a/cache/../files/x"))
        assertFalse(ShellFileService.isCacheFile("/storage/emulated/0/Android/data/../../DCIM/x.jpg"))
        assertFalse(ShellFileService.isCacheFile("/storage/emulated/0/Android/data/com.a/cache"))
        assertFalse(ShellFileService.isCacheFile("/storage/emulated/0/Pictures/a/cache/x.tmp"))
    }

    @Test fun chosenFilesBlockAndroidFolderAndChatBackups() {
        val root = File(System.getProperty("java.io.tmpdir"), "apex_pg_root").apply { mkdirs() }.canonicalFile
        fun f(rel: String) = File(root, rel).also { it.parentFile.mkdirs(); it.writeBytes(ByteArray(4)) }
        assertTrue(PathGuard.mayDeleteChosenFile(f("Movies/trip.mp4"), root))
        assertFalse(PathGuard.mayDeleteChosenFile(f("Android/data/com.a/files/x.bin"), root))
        assertFalse(PathGuard.mayDeleteChosenFile(f("WhatsApp/Databases/msgstore.db.crypt14"), root))
        assertFalse(PathGuard.mayDeleteChosenFile(f("Download/passwords.txt"), root))
    }
}
