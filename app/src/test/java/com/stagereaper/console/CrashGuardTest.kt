package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** v7.1.9 (M1) — log local da queda, lido uma vez na abertura seguinte. */
class CrashGuardTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun writeThenConsumeOnce() {
        val dir = tmp.newFolder("crash")
        assertNull(StageCrashGuard.consume(dir))
        StageCrashGuard.write(dir, "7.1", "main", IllegalStateException("motor sumiu"), 0L)
        val info = StageCrashGuard.consume(dir)
        assertNotNull(info)
        assertEquals("java.lang.IllegalStateException: motor sumiu", info!!.summary)
        assertTrue(info.log.contains("StageReaper 7.1"))
        assertNull(StageCrashGuard.consume(dir))          // a próxima abertura já é normal
        assertTrue(java.io.File(dir, "previous_crash.txt").isFile)
    }
}
