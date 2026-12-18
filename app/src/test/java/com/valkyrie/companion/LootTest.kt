package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Loot vault model + codec (pure, no Android deps). */
class LootTest {

    @Test fun roundTripsAllFields() {
        val l = Loot("l1", 42L, "t1", LootKind.HASH, "admin\u0001hash", "5f4dcc3b\n2nd", LootStatus.QUEUED)
        assertEquals(l, LootCodec.decode(LootCodec.encode(l)))
    }

    @Test fun roundTripsNullTarget() {
        val l = Loot("l2", 0L, null, LootKind.NOTE, "note", "body", LootStatus.NEW)
        assertEquals(l, LootCodec.decode(LootCodec.encode(l)))
    }

    @Test fun corruptIsNull() {
        assertNull(LootCodec.decode(""))
        assertNull(LootCodec.decode("nonsense"))
    }

    @Test fun kindAndStatusSurvive() {
        for (k in LootKind.entries) for (s in LootStatus.entries) {
            val l = Loot("x", 1L, null, k, "n", "v", s)
            val back = LootCodec.decode(LootCodec.encode(l))!!
            assertEquals(k, back.kind); assertEquals(s, back.status)
        }
    }
}
