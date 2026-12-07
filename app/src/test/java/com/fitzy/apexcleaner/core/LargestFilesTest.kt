package com.fitzy.apexcleaner.core

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LargestFilesTest {
    private fun tmp(): File = Files.createTempDirectory("apexlf").toFile().canonicalFile

    private fun file(root: File, rel: String, size: Int): File =
        File(root, rel).also { it.parentFile.mkdirs(); it.writeBytes(ByteArray(size)) }

    @Test fun listsBiggestFirstAndHonoursLimitAndMinimum() {
        val r = tmp()
        file(r, "Movies/big.mkv", 5000); file(r, "Download/mid.zip", 3000); file(r, "Download/small.bin", 10)
        val got = LargestFiles.scan(r, limit = 2, minBytes = 100)
        assertEquals(listOf("big.mkv", "mid.zip"), got.map { it.name })
    }

    @Test fun skipsAndroidFolderAndSettingsLikeFiles() {
        val r = tmp()
        file(r, "Android/data/com.x/files/huge.bin", 9000)
        file(r, "Download/app.db", 9000)
        file(r, "Download/my_token_backup.bin", 9000)
        file(r, "Download/ok.bin", 100)
        assertEquals(listOf("ok.bin"), LargestFiles.scan(r, minBytes = 50).map { it.name })
    }

    @Test fun neverDeletesOutsideRootOrThroughLinks() {
        val r = tmp(); val outside = tmp()
        val secret = file(outside, "keep.bin", 100)
        assertFalse(PathGuard.mayDeleteChosenFile(secret, r))
        val link = File(r, "Download/link.bin").also { it.parentFile.mkdirs() }
        Files.createSymbolicLink(link.toPath(), secret.toPath())
        assertFalse(PathGuard.mayDeleteChosenFile(link, r))
        assertTrue(secret.exists())
    }

    @Test fun deleteRemovesOnlyAllowedChosenFiles() {
        val r = tmp()
        val a = file(r, "Movies/a.mkv", 100)
        val prefs = file(r, "Download/shared_prefs/x.bin", 100)
        val (n, bytes) = LargestFiles.delete(r, listOf(BigFile(a.path, 100, 0), BigFile(prefs.path, 100, 0)))
        assertEquals(1, n); assertEquals(100L, bytes)
        assertFalse(a.exists()); assertTrue(prefs.exists())
    }
}
