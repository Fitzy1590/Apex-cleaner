package com.fitzy.apexcleaner.core

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceToolsTest {
    private val day = 86_400_000L
    private fun tmp(): File = Files.createTempDirectory("apexst").toFile().canonicalFile
    private fun file(root: File, rel: String, size: Int, ageDays: Int = 0, fill: Byte = 0): File =
        File(root, rel).also { it.parentFile.mkdirs(); it.writeBytes(ByteArray(size) { fill }); it.setLastModified(System.currentTimeMillis() - ageDays * day) }

    @Test fun duplicatesKeepNewestAndIgnoreDifferentContent() {
        val r = tmp()
        file(r, "DCIM/a.jpg", 2000, ageDays = 10, fill = 7)
        file(r, "Download/a_copy.jpg", 2000, ageDays = 1, fill = 7)
        file(r, "Download/other.jpg", 2000, ageDays = 1, fill = 9)
        val g = Duplicates.find(r, minBytes = 1000)
        assertEquals(1, g.size)
        assertEquals("a_copy.jpg", g[0].keep.name)
        assertEquals(listOf("a.jpg"), g[0].extras.map { it.name })
    }

    @Test fun duplicatesSkipAndroidFolder() {
        val r = tmp()
        file(r, "Android/data/x/a.jpg", 2000, fill = 1); file(r, "Pictures/a.jpg", 2000, fill = 1)
        assertTrue(Duplicates.find(r, minBytes = 1000).isEmpty())
    }

    @Test fun sweepOnlyListsOldFilesInsideItsFolders() {
        val r = tmp()
        file(r, "Pictures/Screenshots/old.png", 10, ageDays = 40)
        file(r, "Pictures/Screenshots/new.png", 10, ageDays = 2)
        file(r, "Pictures/Other/old.png", 10, ageDays = 400)
        val got = MediaSweep.scan(r, MediaSweep.captureKinds, System.currentTimeMillis())
        assertEquals(listOf("old.png"), got.single().files.map { it.name })
        assertTrue(got.single().files.single().path.contains("Screenshots"))
    }

    @Test fun chatSweepSkipsSentPrivateAndBackups() {
        val r = tmp()
        val base = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images"
        file(r, "$base/IMG-1.jpg", 10, ageDays = 90)
        file(r, "$base/Sent/IMG-2.jpg", 10, ageDays = 90)
        file(r, "$base/Private/IMG-3.jpg", 10, ageDays = 90)
        file(r, "Android/media/com.whatsapp/WhatsApp/Databases/msgstore.db.crypt14", 10, ageDays = 90)
        val g = MediaSweep.scan(r, MediaSweep.chatKinds, System.currentTimeMillis()).single()
        assertEquals(listOf("IMG-1.jpg"), g.files.map { it.name })
    }

    @Test fun sweepDeleteRechecksAgeAndFolder() {
        val r = tmp()
        val old = file(r, "Pictures/Screenshots/old.png", 10, ageDays = 40)
        val young = file(r, "Pictures/Screenshots/young.png", 10, ageDays = 1)
        val stray = file(r, "Download/stray.png", 10, ageDays = 90)
        val kind = MediaSweep.captureKinds[0]
        val grp = SweepGroup(kind, listOf(old, young, stray).map { BigFile(it.path, 10, it.lastModified()) })
        val (n, _) = MediaSweep.delete(r, listOf(grp), System.currentTimeMillis())
        assertEquals(1, n); assertFalse(old.exists()); assertTrue(young.exists()); assertTrue(stray.exists())
    }

    @Test fun meminfoParsedAndMergedPerApp() {
        val out = "Total PSS by process:\n    412,345K: com.fb.katana (pid 1 / activities)\n    100,000K: com.fb.katana:remote (pid 2)\n     95,123K: system (pid 3)\n\nTotal PSS by OOM adjustment:\n  1K: nope\n"
        val procs = PerfRules.parseMeminfo(out)
        assertEquals(3, procs.size)
        assertEquals("com.fb.katana" to 512_345L, PerfRules.memoryByApp(procs).first())
    }

    @Test fun alarmAppsNeverSleepAndDeepLevelExists() {
        assertTrue(PerfRules.looksLikeAlarmApp("com.urbandroid.sleep.alarmclock"))
        assertTrue(PerfRules.looksLikeAlarmApp("com.sec.android.app.clockpackage"))
        assertFalse(PerfRules.looksLikeAlarmApp("com.facebook.katana"))
        val a = AppLite("com.some.alarmy", "Alarmy", 1, 1, 0, false)
        assertTrue(PerfRules.sleepy(listOf(a), emptySet(), 100 * 86_400_000L).isEmpty())
        assertEquals(45, PerfRules.allowedBuckets["restricted"])
    }

    @Test fun filtersPickVideosDownloadsAndOld() {
        val now = 1_000L * day
        val l = listOf(BigFile("/s/Movies/a.MP4", 9, now), BigFile("/s/Download/b.zip", 8, now), BigFile("/s/Music/c.mp3", 7, now - 400 * day))
        assertEquals(listOf("a.MP4"), PerfRules.filterBig(l, PerfRules.FileFilter.Videos, "/s", now).map { it.name })
        assertEquals(listOf("b.zip"), PerfRules.filterBig(l, PerfRules.FileFilter.Downloads, "/s", now).map { it.name })
        assertEquals(listOf("c.mp3"), PerfRules.filterBig(l, PerfRules.FileFilter.Old, "/s", now).map { it.name })
    }
}
