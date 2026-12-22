package com.fitzy.apexcleaner.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BackupTest {
    @Test fun choicesSurviveSaveAndRestore() {
        val files = mapOf(
            "settings" to mapOf("night_clean" to false, "sleep_level" to "restricted"),
            "whitelist" to mapOf("packages" to setOf("a.b", "c.d")),
            "charging" to mapOf("limit" to 80, "hot" to 42f),
        )
        val back = Backup.decode(Backup.encode(files))
        for ((file, values) in files) assertEquals(values, back[file])
    }

    @Test fun pinAndAppliedChangesAreLeftOut() {
        val text = Backup.encode(mapOf("quiet_hours" to mapOf("pin" to "secret"), "perf_tools" to mapOf("slept" to setOf("a.b"))))
        assertFalse(text.contains("secret") || text.contains("slept"))
    }

    @Test fun wrongKindOfValueIsSkipped() =
        assertEquals(emptyMap<String, Any>(), Backup.decode("""{"apexBackup":1,"files":{"settings":{"night_clean":"yes","other":true}}}""")["settings"])

    @Test(expected = Exception::class) fun otherFilesAreRefused() { Backup.decode("""{"hello":1}""") }
}
