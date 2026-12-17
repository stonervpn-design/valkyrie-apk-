package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** JVM unit tests for the pure Finding model + codec (no Android deps). */
class FindingTest {

    @Test fun roundTripsWithTargetId() {
        val f = Finding("f1", 123L, "t1", "lanscan", Severity.HIGH, "Open port 23", "telnet on 10.0.0.5")
        assertEquals(f, FindingCodec.decode(FindingCodec.encode(f)))
    }

    @Test fun roundTripsNullTargetAndMultilineDetail() {
        val f = Finding("f2", 0L, null, "http", Severity.INFO, "200 OK", "line1\nline2\ttab")
        assertEquals(f, FindingCodec.decode(FindingCodec.encode(f)))
    }

    @Test fun corruptDecodeIsNull() {
        assertNull(FindingCodec.decode(""))
        assertNull(FindingCodec.decode("garbage"))
    }

    @Test fun severitySurvives() {
        for (sev in Severity.entries) {
            val f = Finding("x", 1L, null, "s", sev, "t", "d")
            assertEquals(sev, FindingCodec.decode(FindingCodec.encode(f))!!.severity)
        }
    }
}
