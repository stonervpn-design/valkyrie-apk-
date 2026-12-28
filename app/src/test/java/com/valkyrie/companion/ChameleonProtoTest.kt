package com.valkyrie.companion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * ChameleonUltra host protocol codec: frame encode/parse round-trip, the LRC framing + resync, and
 * the byte offsets of every response/attack parser and request builder. Pins the wire format against
 * the RRG/nieldk firmware (frame: [0x11][0xEF][cmd u16 BE][status u16 BE][len u16 BE][LRC2][data][LRC3]).
 */
class ChameleonProtoTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    // ---- framing ----
    @Test fun lrcOfSofIsEf() = assertEquals(0xEF.toByte(), ChameleonProto.lrc(bytes(0x11), 0, 1))

    @Test fun frameParseRoundTripNoData() {
        val f = ChameleonProto.frame(ChameleonProto.GET_APP_VERSION, null)
        assertEquals(ChameleonProto.FRAME_OVH, f.size)
        val r = ChameleonProto.parse(f, f.size)
        assertNotNull(r.resp)
        assertEquals(1000, r.resp!!.cmd)
        assertEquals(0, r.resp!!.status)
        assertEquals(0, r.resp!!.data.size)
        assertEquals(f.size, r.consumed)
    }

    @Test fun frameParseRoundTripWithData() {
        val data = bytes(1, 2, 3, 4, 5)
        val f = ChameleonProto.frame(ChameleonProto.MF1_READ_ONE_BLOCK, data)
        assertEquals(ChameleonProto.FRAME_OVH + 5, f.size)
        val r = ChameleonProto.parse(f, f.size)
        assertEquals(2008, r.resp!!.cmd)
        assertArrayEquals(data, r.resp!!.data)
        assertEquals(f.size, r.consumed)
    }

    @Test fun parseReadsBigEndianStatus() {
        val f = ChameleonProto.frame(ChameleonProto.HF14A_SCAN, bytes(9))
        f[4] = 0x00; f[5] = 0x40                       // status = LF_OK (BE)
        f[8] = ChameleonProto.lrc(f, 0, 8)             // head LRC covers status, so recompute
        val r = ChameleonProto.parse(f, f.size)
        assertEquals(0x40, r.resp!!.status)
        assertEquals(2000, r.resp!!.cmd)
    }

    @Test fun parseResyncsToSof() {
        val f = ChameleonProto.frame(ChameleonProto.GET_APP_VERSION, null)
        val noise = bytes(0x00, 0x22, 0x33) + f
        val r = ChameleonProto.parse(noise, noise.size)
        assertNull(r.resp)
        assertEquals(3, r.consumed)                    // drop the 3 bytes before the SOF
        val rem = noise.copyOfRange(3, noise.size)
        assertEquals(1000, ChameleonProto.parse(rem, rem.size).resp!!.cmd)
    }

    @Test fun parseNeedsMoreForPartialFrame() {
        val f = ChameleonProto.frame(ChameleonProto.MF1_READ_ONE_BLOCK, bytes(1, 2, 3, 4, 5))
        val head = f.copyOfRange(0, 5)
        val r = ChameleonProto.parse(head, head.size)
        assertNull(r.resp); assertEquals(0, r.consumed)      // < 9-byte head -> wait
        val bodyShort = f.copyOfRange(0, f.size - 1)
        val r2 = ChameleonProto.parse(bodyShort, bodyShort.size)
        assertNull(r2.resp); assertEquals(0, r2.consumed)    // head ok but data incomplete -> wait
    }

    @Test fun parseRejectsBadDataLrc() {
        val f = ChameleonProto.frame(ChameleonProto.MF1_READ_ONE_BLOCK, bytes(1, 2, 3, 4, 5))
        f[f.size - 1] = (f[f.size - 1] + 1).toByte()         // corrupt LRC3
        val r = ChameleonProto.parse(f, f.size)
        assertNull(r.resp); assertEquals(1, r.consumed)      // drop 1 and retry
    }

    @Test fun u16AndU32AreBigEndianUnsigned() {
        assertEquals(0x1234, ChameleonProto.getU16(bytes(0x12, 0x34), 0))
        assertEquals(0xDEADBEEFL, ChameleonProto.getU32(bytes(0xDE, 0xAD, 0xBE, 0xEF), 0))
    }

    // ---- response parsers ----
    @Test fun parsesHf14aScan() {
        val h = ChameleonProto.parseHf14a(bytes(4, 1, 2, 3, 4, 0, 4, 8))!!
        assertArrayEquals(bytes(1, 2, 3, 4), h.uid)
        assertArrayEquals(bytes(0, 4), h.atqa)
        assertEquals(8, h.sak)
        assertNull(ChameleonProto.parseHf14a(bytes(4, 1, 2, 3)))   // truncated
    }

    @Test fun parsesEm410xScan() {
        val e = ChameleonProto.parseEm410x(bytes(0, 100, 0x11, 0x22, 0x33, 0x44, 0x55))!!
        assertEquals(100, e.type)
        assertArrayEquals(bytes(0x11, 0x22, 0x33, 0x44, 0x55), e.id)
        assertNull(ChameleonProto.parseEm410x(bytes(0, 100, 1)))
    }

    @Test fun parsesBattery() {
        val b = ChameleonProto.parseBattery(bytes(0x0F, 0xA0, 85))!!
        assertEquals(4000, b.mv); assertEquals(85, b.pct)
    }

    @Test fun parsesSlotInfoEightSlots() {
        val d = ByteArray(32)
        d[0] = 0x03; d[1] = 0xE8.toByte(); d[2] = 0x01; d[3] = 0x90.toByte()   // slot0 hf=1000 lf=400
        val (hf, lf) = ChameleonProto.parseSlotInfo(d)!!
        assertEquals(8, hf.size); assertEquals(8, lf.size)
        assertEquals(1000, hf[0]); assertEquals(400, lf[0])
        assertNull(ChameleonProto.parseSlotInfo(ByteArray(31)))
    }

    @Test fun parsesHitag2PagesAndNonces() {
        val d = ByteArray(32) { it.toByte() }
        val pages = ChameleonProto.parseHitag2Pages(d)!!
        assertEquals(8, pages.size)
        assertArrayEquals(bytes(0, 1, 2, 3), pages[0])
        assertArrayEquals(bytes(28, 29, 30, 31), pages[7])
        assertNull(ChameleonProto.parseHitag2Pages(ByteArray(31)))

        val nonces = ChameleonProto.parseHitag2Nonces(bytes(2) + ByteArray(16) { it.toByte() })
        assertEquals(2, nonces.size)
        assertArrayEquals(ByteArray(8) { it.toByte() }, nonces[0])
        // claims 3 pairs but only 1 present -> yields the 1 it actually has, no crash
        assertEquals(1, ChameleonProto.parseHitag2Nonces(bytes(3) + ByteArray(8)).size)
    }

    @Test fun parsesDarksideFieldOffsets() {
        // [status][uid4][nt4][par8][ks8][nr4][ar4] = 33 bytes
        val d = ByteArray(33)
        d[0] = 0x11
        d[1] = 0xDE.toByte(); d[2] = 0xAD.toByte(); d[3] = 0xBE.toByte(); d[4] = 0xEF.toByte()  // uid @1
        d[29] = 0x12; d[30] = 0x34; d[31] = 0x56; d[32] = 0x78                                   // ar @29
        val ds = ChameleonProto.parseDarkside(d)!!
        assertEquals(true, ds.full)
        assertEquals(0x11, ds.status)
        assertEquals(0xDEADBEEFL, ds.uid)
        assertEquals(0x12345678L, ds.ar)
        // short frame -> not-full sentinel, no crash
        assertEquals(false, ChameleonProto.parseDarkside(bytes(0x41))!!.full)
    }

    // ---- request builders ----
    @Test fun buildsMf1ReadPayload() =
        assertArrayEquals(bytes(0x60, 4, 1, 2, 3, 4, 5, 6),
            ChameleonProto.mf1Read(ChameleonProto.KEY_A, 4, bytes(1, 2, 3, 4, 5, 6)))

    @Test fun buildsAntiCollPayload() =
        assertArrayEquals(bytes(4, 1, 2, 3, 4, 0, 4, 8, 0),
            ChameleonProto.setAntiColl(bytes(1, 2, 3, 4), bytes(0, 4), 8))

    @Test fun buildsCheckKeysOnBlockPayload() {
        val o = ChameleonProto.mf1CheckKeysOnBlock(10, ChameleonProto.KEY_A, listOf(ByteArray(6) { 1 }, ByteArray(6) { 2 }))
        assertEquals(3 + 12, o.size)
        assertEquals(10.toByte(), o[0]); assertEquals(0x60.toByte(), o[1]); assertEquals(2.toByte(), o[2])
        assertArrayEquals(ByteArray(6) { 1 }, o.copyOfRange(3, 9))
        assertArrayEquals(ByteArray(6) { 2 }, o.copyOfRange(9, 15))
    }
}
