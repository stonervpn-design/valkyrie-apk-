package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Persistent store of Hitag2 keys already recovered on this phone, so a car cracked once
 * never runs the full bitslice search again (the dictionary pass only carries factory keys).
 * Pure logic here (serialize/parse/upsert/find/verify); file I/O is Android-only and untested.
 */
class RecoveredKeyStoreTest {
    private val key = byteArrayOf(0xA3.toByte(), 0x9F.toByte(), 0x2C, 0x9E.toByte(), 0x05, 0xA3.toByte())

    private fun rec(uid: Long, abs: Boolean = true, epoch: Int = 0, ts: Long = 100L) =
        RecoveredKeyStore.Record(uid, key, abs, epoch, f0btn = 2, f0ctrl = 808, ts = ts)

    @Test
    fun serializeParseRoundTrip() {
        val r = rec(0x75E1D628L, abs = true, epoch = 7, ts = 1234L)
        val line = RecoveredKeyStore.serialize(r)
        val back = RecoveredKeyStore.parse(line)!!
        assertEquals(r.uid, back.uid)
        assertTrue(r.key.contentEquals(back.key))
        assertEquals(r.absolute, back.absolute)
        assertEquals(r.epoch, back.epoch)
        assertEquals(r.f0btn, back.f0btn)
        assertEquals(r.f0ctrl, back.f0ctrl)
        assertEquals(r.ts, back.ts)
    }

    @Test
    fun parseRejectsCommentsAndJunk() {
        assertNull(RecoveredKeyStore.parse("# Valkyrie recovered Hitag2 keys"))
        assertNull(RecoveredKeyStore.parse(""))
        assertNull(RecoveredKeyStore.parse("   "))
        assertNull(RecoveredKeyStore.parse("not a record at all"))
        assertNull(RecoveredKeyStore.parse("uid=75E1D628 key=TOOSHORT abs=1 epoch=0 f0btn=2 f0ctrl=808 ts=0"))
    }

    @Test
    fun upsertDedupesByUidNewestWins() {
        val old = rec(0x75E1D628L, epoch = 1, ts = 100L)
        val new = rec(0x75E1D628L, epoch = 2, ts = 200L)
        val other = rec(0x11112222L, epoch = 9, ts = 50L)
        val list = RecoveredKeyStore.upsert(RecoveredKeyStore.upsert(listOf(old), other), new)
        assertEquals(2, list.size)
        val hit = RecoveredKeyStore.find(list, 0x75E1D628L)!!
        assertEquals(2, hit.epoch) // newest replaced the old one, not appended
        assertEquals(9, RecoveredKeyStore.find(list, 0x11112222L)!!.epoch)
        assertNull(RecoveredKeyStore.find(list, 0xDEADBEEFL))
    }

    @Test
    fun removeDropsMatchingUidAndKeepsOrderOfOthers() {
        val a = rec(0x11112222L, epoch = 1)
        val b = rec(0x75E1D628L, epoch = 2)
        val c = rec(0x33334444L, epoch = 3)
        val out = RecoveredKeyStore.remove(listOf(a, b, c), 0x75E1D628L)
        assertEquals(2, out.size)
        assertNull(RecoveredKeyStore.find(out, 0x75E1D628L))
        assertEquals(1, out[0].epoch) // order of survivors preserved
        assertEquals(3, out[1].epoch)
    }

    @Test
    fun removeMasksUidToLow32Bits() {
        val b = rec(0x75E1D628L, epoch = 2)
        // caller passes a uid with junk high bits set; must still match the 32-bit-stored record
        val out = RecoveredKeyStore.remove(listOf(b), -0x8A1E29D8L /* 0xFFFFFFFF_75E1D628 */)
        assertTrue(out.isEmpty())
    }

    @Test
    fun removeAbsentUidLeavesListUnchanged() {
        val list = listOf(rec(0x11112222L), rec(0x33334444L))
        val out = RecoveredKeyStore.remove(list, 0xDEADBEEFL)
        assertEquals(2, out.size)
    }

    @Test
    fun reproducesAllTrueWhenEveryFrameMatches() {
        val r = rec(0x75E1D628L)
        val btn = intArrayOf(2, 2, 2)
        val ctrl = intArrayOf(808, 759, 812)
        val hop = longArrayOf(0xE25B412AL, 0xE2F6058AL, 0xE2DA7BC5L)
        // injected predictor: reproduce the captured hops exactly
        val ok = RecoveredKeyStore.reproducesAll(r, btn, ctrl, hop) { _, b, c ->
            when (c) { 808 -> 0xE25B412AL; 759 -> 0xE2F6058AL; 812 -> 0xE2DA7BC5L; else -> 0L }.also { require(b == 2) }
        }
        assertTrue(ok)
    }

    @Test
    fun reproducesAllFalseOnAnyMismatch() {
        val r = rec(0x75E1D628L)
        val btn = intArrayOf(2, 2)
        val ctrl = intArrayOf(808, 759)
        val hop = longArrayOf(0xE25B412AL, 0xE2F6058AL)
        val ok = RecoveredKeyStore.reproducesAll(r, btn, ctrl, hop) { _, _, c ->
            if (c == 808) 0xE25B412AL else 0xDEADBEEFL // second frame wrong
        }
        assertFalse(ok)
    }

    @Test
    fun reproducesAllIgnoresHighBitsOfHop() {
        // predictor returns a value with junk in the high 32 bits; comparison is masked to 32 bits
        val r = rec(0x75E1D628L)
        val ok = RecoveredKeyStore.reproducesAll(r, intArrayOf(2), intArrayOf(808), longArrayOf(0xE25B412AL)) { _, _, _ ->
            0x7777_7777_E25B_412AL
        }
        assertTrue(ok)
    }
}
