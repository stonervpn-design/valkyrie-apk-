package com.valkyrie.companion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests the hand-rolled Flipper RPC protobuf codec. Encoder vectors are byte-exact against an
 * independent Python protobuf oracle; the counter-based GUI encoders are checked structurally with
 * a separate in-test decoder (command_id varies, so bytes can't be fixed). Parser blobs are
 * hand-built from the same oracle.
 */
class ProtoTest {
    private fun hex(h: String) = ByteArray(h.length / 2) { ((Character.digit(h[it * 2], 16) shl 4) or Character.digit(h[it * 2 + 1], 16)).toByte() }
    private fun hx(b: ByteArray) = b.joinToString("") { "%02X".format(it) }

    // independent flat protobuf decoder: field -> list of values (Long for varint, ByteArray for len-delimited)
    private fun decode(b: ByteArray, start: Int, end: Int): Map<Int, List<Any>> {
        val m = HashMap<Int, MutableList<Any>>(); var p = start
        fun vint(): Long { var sh = 0; var r = 0L; while (p < end) { val c = b[p++].toInt() and 0xFF; r = r or ((c.toLong() and 0x7F) shl sh); if (c and 0x80 == 0) break; sh += 7 }; return r }
        while (p < end) {
            val t = vint(); val f = (t ushr 3).toInt(); val w = (t and 7).toInt()
            val v: Any = when (w) { 0 -> vint(); 2 -> { val l = vint().toInt(); val s = p; p += l; b.copyOfRange(s, s + l) }; else -> { p = end; 0L } }
            m.getOrPut(f) { ArrayList() }.add(v)
        }
        return m
    }
    private fun stripDelim(b: ByteArray): ByteArray { var p = 0; while (b[p].toInt() and 0x80 != 0) p++; return b.copyOfRange(p + 1, b.size) }

    // ---- byte-exact encoders (deterministic cmdId) ----
    @Test fun readRequestWireFormat() = assertEquals("0C08054A080A062F6578742F74", hx(Proto.readRequest(5, "/ext/t")))
    @Test fun deleteRecursiveWireFormat() = assertEquals("0A080762060A022F611001", hx(Proto.deleteRequest(7, "/a", true)))
    @Test fun rebootWireFormat() = assertEquals("070803FA01020802", hx(Proto.rebootRequest(3, 2)))
    @Test fun setDateTimeWireFormat() =
        assertEquals("160808AA02110A0F080D102D181E2006280130EA0F3802", hx(Proto.setDateTimeRequest(8, 13, 45, 30, 6, 1, 2026, 2)))
    @Test fun deviceInfoEmptyContentWireFormat() = assertEquals("050801820200", hx(Proto.deviceInfoRequest(1)))

    // ---- structural (counter-based) encoders ----
    @Test fun sendInputCarriesKeyAndType() {
        val body = stripDelim(Proto.sendInput(Proto.KEY_OK, Proto.TYPE_SHORT))
        val top = decode(body, 0, body.size)
        assertTrue("has command_id", top.containsKey(1))
        val sub = top[23]!![0] as ByteArray            // gui_send_input_event_request
        val f = decode(sub, 0, sub.size)
        assertEquals(Proto.KEY_OK.toLong(), f[1]!![0])
        assertEquals(Proto.TYPE_SHORT.toLong(), f[2]!![0])
    }

    @Test fun startScreenStreamHasEmptySubMessage() {
        val body = stripDelim(Proto.startScreenStream())
        val top = decode(body, 0, body.size)
        assertEquals(0, (top[20]!![0] as ByteArray).size)   // field 20, zero-length
    }

    @Test fun writeRequestNestsPathAndData() {
        val body = stripDelim(Proto.writeRequest(5, "/p", "DATA".toByteArray(), false))
        val content = decode(body, 0, body.size)[11]!![0] as ByteArray   // storage_write_request
        val inner = decode(content, 0, content.size)
        assertEquals("/p", String(inner[1]!![0] as ByteArray))
        val file = inner[2]!![0] as ByteArray
        assertArrayEquals("DATA".toByteArray(), decode(file, 0, file.size)[4]!![0] as ByteArray)
    }

    // ---- parsers ----
    @Test fun parsesReadResponse() {
        val r = Proto.parseResponse(hex("0805100052060A0422024849"))
        assertEquals(5, r.cmdId); assertEquals(0, r.status)
        assertArrayEquals("HI".toByteArray(), r.readData)
    }

    @Test fun parsesDirectoryListing() {
        val r = Proto.parseResponse(hex("080742190A0A08011204646F637318000A0B08001205612E747874180C"))
        assertEquals(7, r.cmdId)
        val f = r.files!!
        assertEquals(2, f.size)
        assertEquals("docs", f[0].name); assertTrue(f[0].isDir)
        assertEquals("a.txt", f[1].name); assertTrue(!f[1].isDir); assertEquals(12L, f[1].size)
    }

    @Test fun parsesScreenFrame() = assertArrayEquals("ABC".toByteArray(), Proto.parseScreenFrame(hex("0809B201050A03414243")))

    @Test fun parsesKeyValue() = assertEquals("model" to "RM1", Proto.parseKeyValue(hex("0A056D6F64656C1203524D31")))

    @Test fun parsesDateTime() {
        val d = Proto.parseDateTime(hex("0A0D080D102D181E2006280130EA0F"))!!
        assertEquals(Proto.DateTime(2026, 1, 6, 13, 45, 30), d)
    }

    @Test fun parsesUpdateCode() {
        assertEquals(0, Proto.parseUpdateCode(hex("0800")))
        assertEquals(3, Proto.parseUpdateCode(hex("0803")))
    }

    @Test fun parseScreenFrameReturnsNullWhenAbsent() =
        assertNull(Proto.parseScreenFrame(hex("0809")))   // just a command_id, no frame
}
