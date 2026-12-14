package com.valkyrie.companion

import android.content.Context
import java.io.File

/**
 * Persistent store of Hitag2 keys already recovered on this phone.
 *
 * The native crack runs a fast dictionary pass (factory keys only) and, on a miss, the full
 * bitslice search (minutes). A unique per-car key recovered once is NOT a factory key, so without
 * this store the same car would run the full search again on every re-capture. [CrackService]
 * checks this store BEFORE the dictionary pass — a known car resolves instantly — and writes every
 * successful recovery back into it. Mirrors the firmware's on-device SD key dictionary.
 *
 * File: <files>/recovered_hitag2_keys.txt, one human-readable record per line, e.g.
 *   uid=75E1D628 key=A39F2C9E05A3 abs=1 epoch=0 f0btn=2 f0ctrl=808 ts=1700000000000
 * `abs=1` is an absolute 48-bit key (predict with epoch); `abs=0` is a clone secret (predict with
 * the frame-0 button/counter). Lines beginning with `#` are comments.
 */
object RecoveredKeyStore {

    data class Record(
        val uid: Long,
        val key: ByteArray,     // 6 bytes
        val absolute: Boolean,  // true = absolute 48-bit key; false = clone secret
        val epoch: Int,         // used when absolute
        val f0btn: Int,         // frame-0 button (used when !absolute)
        val f0ctrl: Int,        // frame-0 counter (used when !absolute)
        val ts: Long = 0L,      // when recovered (epoch millis), newest wins on upsert
    )

    private const val FILE = "recovered_hitag2_keys.txt"
    private const val HEADER = "# Valkyrie recovered Hitag2 keys (uid -> key). Auto-managed."

    // ---- pure logic (unit tested) ------------------------------------------

    fun serialize(r: Record): String {
        val k = r.key.joinToString("") { "%02X".format(it) }
        return "uid=%08X key=%s abs=%d epoch=%d f0btn=%d f0ctrl=%d ts=%d".format(
            r.uid and 0xFFFFFFFFL, k, if (r.absolute) 1 else 0, r.epoch, r.f0btn, r.f0ctrl, r.ts)
    }

    fun parse(line: String): Record? {
        val t = line.trim()
        if (t.isEmpty() || t.startsWith("#")) return null
        val kv = HashMap<String, String>()
        for (tok in t.split(Regex("\\s+"))) {
            val eq = tok.indexOf('=')
            if (eq <= 0) continue
            kv[tok.substring(0, eq)] = tok.substring(eq + 1)
        }
        val uid = kv["uid"]?.let { runCatching { it.toLong(16) }.getOrNull() } ?: return null
        val keyHex = kv["key"] ?: return null
        if (keyHex.length != 12 || !keyHex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        val key = ByteArray(6) { ((keyHex.substring(it * 2, it * 2 + 2)).toInt(16)).toByte() }
        return Record(
            uid = uid,
            key = key,
            absolute = (kv["abs"] ?: "0") == "1",
            epoch = kv["epoch"]?.toIntOrNull() ?: 0,
            f0btn = kv["f0btn"]?.toIntOrNull() ?: 0,
            f0ctrl = kv["f0ctrl"]?.toIntOrNull() ?: 0,
            ts = kv["ts"]?.toLongOrNull() ?: 0L,
        )
    }

    // ---- firmware SD dictionary export (/ext/subghz/assets/hitag2_keys.txt) ----
    // The on-device dict line is "UID KEY EPOCH SEED" (upper hex, "-" for absent), parsed by
    // lib/subghz/protocols/hitag2_key_db.c. Only absolute 48-bit keys fill KEY; clone secrets don't.
    const val FIRMWARE_DICT_PATH = "/ext/subghz/assets/hitag2_keys.txt"

    private fun firmwareLine(r: Record): String =
        "%08X %s %d -".format(
            r.uid and 0xFFFFFFFFL, r.key.joinToString("") { "%02X".format(it) }, r.epoch and 0x3FFFF)

    /** Emit a fresh firmware dict (header + one line per absolute key). */
    fun exportFirmwareDict(records: List<Record>): String = mergeFirmwareDict("", records)

    /**
     * Merge the phone's absolute keys into an existing firmware dict, mirroring the firmware's
     * per-UID upsert: lines for other UIDs are preserved, the phone's key wins for its own UID.
     * Device comments are dropped (the dict is auto-managed); a single header is regenerated.
     */
    fun mergeFirmwareDict(existing: String, records: List<Record>): String {
        val phone = records.filter { it.absolute && it.key.size == 6 }
            .associateBy { it.uid and 0xFFFFFFFFL }   // last wins; store is already deduped by uid
        val sb = StringBuilder("# Valkyrie Hitag2 key dictionary (auto-managed; phone + device merged)\n")
        for (raw in existing.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val tok = line.split(Regex("\\s+")).firstOrNull() ?: continue
            val uid = runCatching { tok.toLong(16) }.getOrNull() ?: continue
            if ((uid and 0xFFFFFFFFL) in phone) continue   // phone's version replaces it
            sb.append(line).append('\n')
        }
        for (r in phone.values) sb.append(firmwareLine(r)).append('\n')
        return sb.toString()
    }

    /** Parse a firmware dict into absolute-key records (device → phone). Seed-only / malformed lines skipped. */
    fun importFirmwareDict(text: String): List<Record> {
        val out = ArrayList<Record>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val tok = line.split(Regex("\\s+"))
            if (tok.size < 2) continue
            val uid = runCatching { tok[0].toLong(16) }.getOrNull() ?: continue
            val keyHex = tok[1]
            if (keyHex.length != 12 || !keyHex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) continue
            val key = ByteArray(6) { keyHex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
            out.add(Record(uid, key, true, tok.getOrNull(2)?.toIntOrNull() ?: 0, 0, 0, 0))
        }
        return out
    }

    // ---- Proxmark3 Hitag2 key dictionary (.dic) ----
    // pm3's `lf hitag` dictionary is a flat key list: one 12-hex-char key per line, '#' comments,
    // no UID. Only absolute 48-bit keys are usable keys (clone secrets are not), so those are
    // excluded. Keys are deduplicated across UIDs (one car's key may be shared) and sorted for a
    // stable, diff-friendly file.
    private const val PM3_HEADER =
        "# Valkyrie Hitag2 key dictionary for Proxmark3 (lf hitag) — one 48-bit key per line."

    /** Emit a Proxmark3-compatible .dic of the absolute keys (deduped, uppercase, sorted). */
    fun exportProxmarkDict(records: List<Record>): String {
        val keys = records.filter { it.absolute && it.key.size == 6 }
            .map { r -> r.key.joinToString("") { "%02X".format(it) } }
            .distinct().sorted()
        return (listOf(PM3_HEADER) + keys).joinToString("\n") + "\n"
    }

    /** Parse a Proxmark3 .dic into 6-byte keys (case-insensitive, deduped; comments/malformed skipped). */
    fun importProxmarkDict(text: String): List<ByteArray> {
        val seen = LinkedHashMap<String, ByteArray>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val tok = line.split(Regex("\\s+")).firstOrNull() ?: continue
            if (tok.length != 12 || !tok.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) continue
            val up = tok.uppercase()
            if (up !in seen) seen[up] = ByteArray(6) { tok.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        }
        return seen.values.toList()
    }

    /** Add [incoming] records only for UIDs not already in [existing] — existing wins (richer metadata). */
    fun addMissing(existing: List<Record>, incoming: List<Record>): List<Record> {
        val have = existing.map { it.uid and 0xFFFFFFFFL }.toSet()
        return existing + incoming.filterNot { (it.uid and 0xFFFFFFFFL) in have }
    }

    /** Insert [r], replacing any existing record for the same uid (newest wins — never appends a dupe). */
    fun upsert(existing: List<Record>, r: Record): List<Record> =
        existing.filterNot { (it.uid and 0xFFFFFFFFL) == (r.uid and 0xFFFFFFFFL) } + r

    /** Drop the record for [uid] (32-bit masked); survivors keep their order. Absent uid → unchanged. */
    fun remove(existing: List<Record>, uid: Long): List<Record> =
        existing.filterNot { (it.uid and 0xFFFFFFFFL) == (uid and 0xFFFFFFFFL) }

    fun find(records: List<Record>, uid: Long): Record? =
        records.firstOrNull { (it.uid and 0xFFFFFFFFL) == (uid and 0xFFFFFFFFL) }

    /**
     * True iff the cached key reproduces every captured frame. [predict] returns the hop the key
     * yields for a given (button, counter); comparison is masked to 32 bits (the wire hop width).
     */
    fun reproducesAll(
        r: Record,
        btn: IntArray,
        ctrl: IntArray,
        hop: LongArray,
        predict: (Record, Int, Int) -> Long,
    ): Boolean {
        if (hop.isEmpty() || btn.size != hop.size || ctrl.size != hop.size) return false
        for (i in hop.indices) {
            if ((predict(r, btn[i], ctrl[i]) and 0xFFFFFFFFL) != (hop[i] and 0xFFFFFFFFL)) return false
        }
        return true
    }

    // ---- Android file I/O (not unit tested) --------------------------------

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)

    fun load(ctx: Context): List<Record> {
        val f = file(ctx)
        if (!f.exists()) return emptyList()
        return runCatching { f.readLines().mapNotNull { parse(it) } }.getOrDefault(emptyList())
    }

    fun save(ctx: Context, records: List<Record>) {
        runCatching {
            file(ctx).writeText((listOf(HEADER) + records.map { serialize(it) }).joinToString("\n") + "\n")
        }
    }

    /** Load, upsert the new record, save. Returns the updated list. */
    fun record(ctx: Context, r: Record): List<Record> {
        val updated = upsert(load(ctx), r)
        save(ctx, updated)
        return updated
    }

    /** Load, drop [uid], save. Returns the updated list. */
    fun forget(ctx: Context, uid: Long): List<Record> {
        val updated = remove(load(ctx), uid)
        save(ctx, updated)
        return updated
    }
}
