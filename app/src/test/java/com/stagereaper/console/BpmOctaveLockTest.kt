package com.stagereaper.console

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v6.3: trava de oitava do BPM da grade neural contra o .beatmap v5 (±15%). */
class BpmOctaveLockTest {
    private fun grid(bpm: Double, n: Int, t0: Double = 0.2) = DoubleArray(n) { t0 + it * 60.0 / bpm }

    @Test
    fun sameOctaveIsKept() {
        val b = grid(120.0, 40)
        val r = BpmOctaveLock.fold(b, 121.4)
        assertEquals(BpmOctaveLock.Fold.SAME, r.fold)
        assertArrayEquals(b, r.beats!!, 0.0)
    }

    @Test
    fun halfTimeGetsTheMiddleBeats() {
        // A Vila: Beat This! 69,8 BPM × .beatmap 140,1
        val r = BpmOctaveLock.fold(grid(69.77, 20), 140.11)
        assertEquals(BpmOctaveLock.Fold.DOUBLED, r.fold)
        assertEquals(39, r.beats!!.size)
        assertEquals(139.54, 60.0 / BpmOctaveLock.medianInterval(r.beats!!), 0.01)
    }

    @Test
    fun doubleTimeKeepsThePhaseWithTheStrongerDownbeat() {
        val b = grid(240.0, 41)
        val odd = BpmOctaveLock.fold(b, 120.0) { i -> if (i % 2 == 1) 1.0 else 0.0 }
        assertEquals(BpmOctaveLock.Fold.HALVED, odd.fold)
        assertEquals(20, odd.beats!!.size)
        assertEquals(b[1], odd.beats!![0], 0.0)
        val even = BpmOctaveLock.fold(b, 120.0)
        assertEquals(21, even.beats!!.size)
        assertEquals(b[0], even.beats!![0], 0.0)
    }

    @Test
    fun otherRatiosAreRejected() {
        // Spring Yard Zone: 333 BPM instável × 100 BPM; 1,5× (tercinas) também não é a mesma grade
        assertNull(BpmOctaveLock.fold(grid(333.3, 60), 100.0).beats)
        assertEquals(BpmOctaveLock.Fold.REJECTED, BpmOctaveLock.fold(grid(180.0, 40), 120.0).fold)
    }
}
