package com.valkyrie.companion

import com.valkyrie.companion.RecoveredKeyStore.Record
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests exporting the phone's recovered keys to the firmware's on-SD dictionary format
 * (/ext/subghz/assets/hitag2_keys.txt): "UID KEY EPOCH SEED", upper hex, "-" for absent fields.
 * Only absolute 48-bit keys map (the firmware KEY field); clone secrets have no absolute key.
 * Merge mirrors the firmware's per-UID upsert so a push never clobbers device-found keys.
 */
class RecoveredKeyExportTest {
    private fun abs(uid: Long, keyHex: String, epoch: Int) =
        Record(uid, ByteArray(6) { keyHex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }, true, epoch, 0, 0, 0)
    private fun clone(uid: Long) = Record(uid, ByteArray(6), false, 0, 2, 0x808, 0)

    // the firmware's accepted line shape (hitag2_key_db_parse_line): UID(8hex) KEY(12hex or -) EPOCH(dec) SEED(8hex or -)
    private val ABS_LINE = Regex("^[0-9A-F]{8} [0-9A-F]{12} \\d+ -$")
    private fun dataLines(s: String) = s.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toList()

    @Test fun exportsAbsoluteKeyInFirmwareFormat() {
        val out = RecoveredKeyStore.exportFirmwareDict(listOf(abs(0x75E1D628, "A39F2C9E05A3", 0)))
        assertTrue("has a header comment", out.lineSequence().any { it.startsWith("#") })
        assertEquals(listOf("75E1D628 A39F2C9E05A3 0 -"), dataLines(out))
    }

    @Test fun skipsCloneSecrets() {
        val out = RecoveredKeyStore.exportFirmwareDict(listOf(clone(0x11223344), abs(0xAABBCCDD, "010203040506", 7)))
        assertEquals(listOf("AABBCCDD 010203040506 7 -"), dataLines(out))
    }

    @Test fun everyEmittedLineMatchesFirmwareGrammar() {
        val out = RecoveredKeyStore.exportFirmwareDict(
            listOf(abs(0x00000001, "0A0B0C0D0E0F", 131071), abs(0xFFFFFFFF, "FFFFFFFFFFFF", 0)))
        dataLines(out).forEach { assertTrue("'$it' matches firmware grammar", ABS_LINE.matches(it)) }
    }

    @Test fun mergeReplacesMatchingUidAndKeepsOthers() {
        val existing = "# old header\nAABBCCDD 010203040506 5 -\n75E1D628 FFFFFFFFFFFF 9 -\n"
        val out = RecoveredKeyStore.mergeFirmwareDict(existing, listOf(abs(0x75E1D628, "A39F2C9E05A3", 0)))
        val lines = dataLines(out)
        assertTrue("keeps the other device key", lines.contains("AABBCCDD 010203040506 5 -"))
        assertTrue("phone key wins for its uid", lines.contains("75E1D628 A39F2C9E05A3 0 -"))
        assertFalse("old value for that uid is gone", out.contains("FFFFFFFFFFFF"))
        assertEquals(2, lines.size)
    }

    @Test fun mergeOnEmptyEqualsExport() {
        val recs = listOf(abs(0x12345678, "AABBCCDDEEFF", 3))
        assertEquals(dataLines(RecoveredKeyStore.exportFirmwareDict(recs)), dataLines(RecoveredKeyStore.mergeFirmwareDict("", recs)))
    }

    @Test fun mergeDropsDeviceCommentsButKeepsDataForOtherUids() {
        val existing = "# a\n# b\n01020304 112233445566 1 -\n"
        val out = RecoveredKeyStore.mergeFirmwareDict(existing, listOf(abs(0x99999999, "AABBCCDDEEFF", 0)))
        assertEquals(listOf("01020304 112233445566 1 -", "99999999 AABBCCDDEEFF 0 -"), dataLines(out))
    }

    @Test fun importsAbsoluteKeysAndSkipsSeedOnlyAndGarbage() {
        val text = "# header\n75E1D628 A39F2C9E05A3 42 -\nAABBCCDD - - 12345678\n0102 badkeyhere 0 -\n"
        val recs = RecoveredKeyStore.importFirmwareDict(text)
        assertEquals(1, recs.size)
        val r = recs[0]
        assertEquals(0x75E1D628L, r.uid and 0xFFFFFFFFL)
        assertEquals("A39F2C9E05A3", r.key.joinToString("") { "%02X".format(it) })
        assertTrue(r.absolute); assertEquals(42, r.epoch)
    }

    @Test fun importExportRoundTripPreservesAbsoluteLines() {
        val recs = listOf(abs(0x75E1D628, "A39F2C9E05A3", 0), abs(0xAABBCCDD, "010203040506", 7))
        val dict = RecoveredKeyStore.exportFirmwareDict(recs)
        val reimported = RecoveredKeyStore.importFirmwareDict(dict)
        assertEquals(dataLines(dict).toSet(), dataLines(RecoveredKeyStore.exportFirmwareDict(reimported)).toSet())
    }

    @Test fun addMissingAddsDeviceOnlyKeysAndKeepsPhoneVersion() {
        val phone = listOf(abs(0x75E1D628, "A39F2C9E05A3", 0))           // phone already has this car
        val device = listOf(abs(0x75E1D628, "FFFFFFFFFFFF", 9), abs(0xAABBCCDD, "010203040506", 1)) // device: dup + new
        val merged = RecoveredKeyStore.addMissing(phone, device)
        assertEquals(2, merged.size)
        // phone's record for the shared uid is unchanged (not overwritten by the device's)
        assertEquals("A39F2C9E05A3", RecoveredKeyStore.find(merged, 0x75E1D628)!!.key.joinToString("") { "%02X".format(it) })
        // the device-only key was pulled in
        assertNotNull(RecoveredKeyStore.find(merged, 0xAABBCCDD))
    }

    // ---- Proxmark3 .dic export/import (one 12-hex key per line, '#' comments) ----
    private fun hex6(b: ByteArray) = b.joinToString("") { "%02X".format(it) }

    @Test fun proxmarkExportEmitsOneUppercaseKeyPerLineWithHeader() {
        val out = RecoveredKeyStore.exportProxmarkDict(listOf(abs(0x75E1D628, "a39f2c9e05a3", 0)))
        assertTrue("has a header comment", out.lineSequence().any { it.startsWith("#") })
        assertEquals(listOf("A39F2C9E05A3"), dataLines(out))
    }

    @Test fun proxmarkExportExcludesCloneSecrets() {
        val out = RecoveredKeyStore.exportProxmarkDict(listOf(clone(0x11223344), abs(0xAABBCCDD, "010203040506", 7)))
        assertEquals(listOf("010203040506"), dataLines(out))
    }

    @Test fun proxmarkExportDedupesSharedKeyAcrossUidsAndSorts() {
        // two UIDs, same key, plus a lower key → one deduped line each, sorted ascending
        val out = RecoveredKeyStore.exportProxmarkDict(listOf(
            abs(0x75E1D628, "A39F2C9E05A3", 0),
            abs(0x11223344, "A39F2C9E05A3", 1),   // duplicate key, different UID
            abs(0x99887766, "0011223344FF", 2),
        ))
        assertEquals(listOf("0011223344FF", "A39F2C9E05A3"), dataLines(out))
    }

    @Test fun proxmarkImportParsesValidKeysAndSkipsCommentsBlanksAndMalformed() {
        val text = "# pm3 dict\n\nA39F2C9E05A3\n0011223344ff\nshort\nTOOLONGTOOLONG0\n"
        val keys = RecoveredKeyStore.importProxmarkDict(text)
        assertEquals(2, keys.size)
        assertEquals("A39F2C9E05A3", hex6(keys[0]))
        assertEquals("0011223344FF", hex6(keys[1])) // case-normalised on parse
    }

    @Test fun proxmarkImportDedupesCaseInsensitively() {
        val keys = RecoveredKeyStore.importProxmarkDict("a39f2c9e05a3\nA39F2C9E05A3\n")
        assertEquals(1, keys.size)
    }

    @Test fun proxmarkExportImportRoundTripYieldsAbsoluteKeySet() {
        val recs = listOf(
            abs(0x75E1D628, "A39F2C9E05A3", 0),
            abs(0xAABBCCDD, "010203040506", 7),
            clone(0x11223344),                        // excluded from a key dict
        )
        val keys = RecoveredKeyStore.importProxmarkDict(RecoveredKeyStore.exportProxmarkDict(recs))
        assertEquals(setOf("010203040506", "A39F2C9E05A3"), keys.map { hex6(it) }.toSet())
    }
}
