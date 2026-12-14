package com.valkyrie.companion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream

/** The varint-length-delimited PB_Main reassembler, shared by BLE + USB transports. */
class RpcFramingTest {
    private fun varint(o: ByteArrayOutputStream, v: Int) {
        var x = v
        while (true) {
            val b = x and 0x7F
            x = x ushr 7
            if (x != 0) o.write(b or 0x80) else { o.write(b); break }
        }
    }

    private fun framed(vararg msgs: ByteArray): ByteArray {
        val o = ByteArrayOutputStream()
        for (m in msgs) { varint(o, m.size); o.write(m) }
        return o.toByteArray()
    }

    private fun collector(): Pair<RpcReassembler, MutableList<ByteArray>> {
        val got = ArrayList<ByteArray>()
        return RpcReassembler { got.add(it) } to got
    }

    @Test
    fun singleMessage() {
        val (r, got) = collector()
        r.feed(framed("hi".toByteArray()))
        assertEquals(1, got.size)
        assertEquals("hi", String(got[0]))
    }

    @Test
    fun twoMessagesInOneFeed() {
        val (r, got) = collector()
        r.feed(framed("aa".toByteArray(), "bbb".toByteArray()))
        assertEquals(2, got.size)
        assertEquals("aa", String(got[0]))
        assertEquals("bbb", String(got[1]))
    }

    @Test
    fun bodySplitAcrossFeeds() {
        val (r, got) = collector()
        val f = framed("hello".toByteArray())
        r.feed(f.copyOfRange(0, 3))
        assertEquals(0, got.size) // body not fully arrived
        r.feed(f.copyOfRange(3, f.size))
        assertEquals(1, got.size)
        assertEquals("hello", String(got[0]))
    }

    @Test
    fun twoByteLengthPrefixSplit() {
        val (r, got) = collector()
        val big = ByteArray(200) { 'x'.code.toByte() } // length varint = 2 bytes (0xC8 0x01)
        val f = framed(big)
        r.feed(f.copyOfRange(0, 1)) // only first length byte
        assertEquals(0, got.size)
        r.feed(f.copyOfRange(1, f.size))
        assertEquals(1, got.size)
        assertEquals(200, got[0].size)
        assertArrayEquals(big, got[0])
    }

    @Test
    fun zeroLengthMessageEmitsEmpty() {
        val (r, got) = collector()
        r.feed(byteArrayOf(0x00)) // varint(0), no body
        assertEquals(1, got.size)
        assertEquals(0, got[0].size)
    }

    @Test
    fun zeroLengthFrameDoesNotStallFollowingMessage() {
        val (r, got) = collector()
        // empty frame immediately followed by a real one in the same feed
        r.feed(byteArrayOf(0x00) + framed("ok".toByteArray()))
        assertEquals(2, got.size)
        assertEquals(0, got[0].size)
        assertEquals("ok", String(got[1]))
    }

    @Test
    fun oversizeLengthIsSkippedThenStreamRecovers() {
        val (r, got) = collector()
        // length varint = 9000 (> 8192 desync cap): 9000 & 0x7F = 0x28 | 0x80 = 0xA8, 9000 >>> 7 = 70 = 0x46
        val badPrefix = byteArrayOf(0xA8.toByte(), 0x46)
        r.feed(badPrefix + framed("ok".toByteArray()))
        // bad prefix consumed, no bogus body emitted, next real frame parses
        assertEquals(1, got.size)
        assertEquals("ok", String(got[0]))
    }

    @Test
    fun resetDiscardsPartialBuffer() {
        val (r, got) = collector()
        val f = framed("hello".toByteArray())
        r.feed(f.copyOfRange(0, 3)) // partial body buffered
        assertEquals(0, got.size)
        r.reset()
        r.feed(framed("fresh".toByteArray())) // must NOT concatenate the stale partial
        assertEquals(1, got.size)
        assertEquals("fresh", String(got[0]))
    }

    @Test
    fun persistentContinuationGarbageIsBoundedThenRecovers() {
        val (r, got) = collector()
        // 17000 continuation bytes never form a length prefix (varint overflow); leftover would
        // grow unbounded without the 16384 cap. After the cap clears buf, a real frame must parse.
        r.feed(ByteArray(17000) { 0x80.toByte() })
        assertEquals(0, got.size)
        r.feed(framed("after".toByteArray()))
        assertEquals(1, got.size)
        assertEquals("after", String(got[0]))
    }
}
