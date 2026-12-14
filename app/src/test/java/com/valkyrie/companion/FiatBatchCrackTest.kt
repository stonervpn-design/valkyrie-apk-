package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Test

class FiatBatchCrackTest {
    private fun frame(uid: Long, btn: Int = 0, ctrl: Int = 0, hop: Long = 0L) =
        FiatCaptures.Frame(uid, btn, ctrl, hop, "f")

    @Test
    fun classifyGroupsByUidAndGatesOnFrameCountAndCache() {
        val frames = listOf(
            frame(0x1111, ctrl = 1), frame(0x1111, ctrl = 2), frame(0x1111, ctrl = 3), // 3 -> CRACKABLE
            frame(0x2222, ctrl = 1),                                                    // 1 -> INSUFFICIENT
            frame(0x3333, ctrl = 1), frame(0x3333, ctrl = 2),                           // 2 but CACHED
        )
        val plans = FiatBatchCrack.classify(frames, cachedUids = setOf(0x3333L))

        assertEquals(3, plans.size)
        val byUid = plans.associateBy { it.uid }
        assertEquals(3, byUid[0x1111L]!!.frames)
        assertEquals(FiatBatchCrack.Status.CRACKABLE, byUid[0x1111L]!!.status)
        assertEquals(FiatBatchCrack.Status.INSUFFICIENT, byUid[0x2222L]!!.status)
        assertEquals(FiatBatchCrack.Status.CACHED, byUid[0x3333L]!!.status)
    }

    @Test
    fun cachedTakesPrecedenceOverFrameCount() {
        // A cached fob with only one frame is still CACHED, not INSUFFICIENT.
        val plans = FiatBatchCrack.classify(listOf(frame(0xABCD)), cachedUids = setOf(0xABCDL))
        assertEquals(FiatBatchCrack.Status.CACHED, plans.single().status)
    }

    @Test
    fun uidsMaskedToU32ForCacheMatch() {
        // Store UID may carry sign-extended high bits; match on the low 32.
        val plans = FiatBatchCrack.classify(
            listOf(frame(0x75E1D628L), frame(0x75E1D628L)),
            cachedUids = setOf(0x175E1D628L), // high bit set; masks to 0x75E1D628
        )
        assertEquals(FiatBatchCrack.Status.CACHED, plans.single().status)
    }
}
