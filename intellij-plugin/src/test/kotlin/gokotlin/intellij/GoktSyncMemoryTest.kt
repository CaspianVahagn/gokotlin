package gokotlin.intellij

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** P-464: the memory decides how many workers a goktSync gets, and whether it starts. */
class GoktSyncMemoryTest {
    private val gb = 1024L * 1024 * 1024

    @Test fun littleMemoryStartsNothing() {
        assertNull(GoktSyncMemory.workers(0, 16))
        assertNull(GoktSyncMemory.workers(3 * gb - 1, 16))
    }

    @Test fun workersGrowWithTheMemoryUpToFour() =
        assertEquals(listOf(1, 1, 2, 4, 4), listOf(3L, 6L, 7L, 11L, 64L).map { GoktSyncMemory.workers(it * gb, 16) })

    @Test fun neverMoreWorkersThanCores() = assertEquals(2, GoktSyncMemory.workers(64 * gb, 2))

    @Test fun unknownMemoryIsTwoWorkers() = assertEquals(2, GoktSyncMemory.workers(null, 16))

    @Test fun readsMemAvailable() {
        assertEquals(18_000_000L * 1024, GoktSyncMemory.parseMemAvailable("MemTotal:       32780000 kB\nMemFree:         1000 kB\nMemAvailable:   18000000 kB\n"))
        assertNull(GoktSyncMemory.parseMemAvailable("MemTotal: 1 kB\n"))
    }
}
