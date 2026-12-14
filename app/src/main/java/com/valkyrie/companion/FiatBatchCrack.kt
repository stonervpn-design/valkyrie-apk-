package com.valkyrie.companion

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Batch Fiat/Hitag2 recovery: crack EVERY fob found in the loaded Fiat V1 captures and store each
 * recovered key in [RecoveredKeyStore] for instant recovery. Reuses the exact solver path from
 * CrackService (NativeSolver.dict -> absolute 48-bit key + epoch; on a miss NativeSolver.recover ->
 * clone secret) and only stores a key that reproduces every one of that fob's captured frames.
 *
 * Unlike the single-fob offload screen (which deliberately requires a manual frame pick), this is
 * an explicit "crack them all" pass the user asked for.
 */
object FiatBatchCrack {

    enum class Status { CACHED, CRACKABLE, INSUFFICIENT }

    /** Pure per-fob plan from the parsed frames + the set of UIDs already in the store. */
    data class FobPlan(val uid: Long, val frames: Int, val status: Status)

    /**
     * Classify each fob (grouped by UID) without touching the native solver:
     *  - CACHED       already in the store (needs only a reproduce-check at crack time),
     *  - CRACKABLE    >= 2 frames, not cached,
     *  - INSUFFICIENT < 2 frames and not cached (a single frame can't recover a key).
     */
    fun classify(frames: List<FiatCaptures.Frame>, cachedUids: Set<Long>): List<FobPlan> =
        frames.groupBy { it.uid and 0xFFFFFFFFL }.map { (uid, fs) ->
            val cached = uid in cachedUids.map { it and 0xFFFFFFFFL }.toSet()
            FobPlan(
                uid = uid,
                frames = fs.size,
                status = when {
                    cached -> Status.CACHED
                    fs.size >= 2 -> Status.CRACKABLE
                    else -> Status.INSUFFICIENT
                },
            )
        }.sortedBy { it.uid }

    data class FobResult(val uid: Long, val ok: Boolean, val detail: String)
    data class BatchResult(val results: List<FobResult>) {
        val recovered get() = results.count { it.ok }
        val total get() = results.size
    }

    /** NativeSolver-backed predict for a candidate record (absolute vs clone secret). */
    private fun predictFor(uid: Long): (RecoveredKeyStore.Record, Int, Int) -> Long = { r, b, c ->
        runCatching {
            if (r.absolute) NativeSolver.predictKey(uid.toInt(), r.key, r.epoch, b, c)
            else NativeSolver.predict(uid.toInt(), r.key, r.f0btn, r.f0ctrl, b, c)
        }.getOrDefault(0L)
    }

    /** Crack one fob. Returns the record to store (or null) + a human detail string. */
    private fun crackFob(
        existing: RecoveredKeyStore.Record?,
        uid: Long,
        frames: List<FiatCaptures.Frame>,
        cores: Int,
    ): Pair<RecoveredKeyStore.Record?, String> {
        val btn = frames.map { it.btn }.toIntArray()
        val ctrl = frames.map { it.ctrl }.toIntArray()
        val hop = frames.map { it.hop and 0xFFFFFFFFL }.toLongArray()
        val predict = predictFor(uid)

        if (existing != null && RecoveredKeyStore.reproducesAll(existing, btn, ctrl, hop, predict)) {
            return existing to "already stored"
        }
        if (hop.size < 2) return null to "need ≥2 frames (have ${hop.size})"
        if (!NativeSolver.available) return null to "solver unavailable"

        var absKey: ByteArray? = null
        var epoch = 0
        val d = runCatching { NativeSolver.dict(uid.toInt(), btn, ctrl, hop, cores) }.getOrNull()
        if (d != null && d.size >= 10) {
            absKey = d.copyOfRange(0, 6)
            epoch = ((d[6].toInt() and 0xFF) shl 24) or ((d[7].toInt() and 0xFF) shl 16) or
                ((d[8].toInt() and 0xFF) shl 8) or (d[9].toInt() and 0xFF)
        }
        val clone =
            if (absKey == null) runCatching { NativeSolver.recover(uid.toInt(), btn, ctrl, hop, cores) }.getOrNull()
            else null
        val res = absKey ?: clone ?: return null to "no key found"
        val isAbs = absKey != null
        val rec = RecoveredKeyStore.Record(
            uid = uid, key = res, absolute = isAbs, epoch = epoch,
            f0btn = btn[0], f0ctrl = ctrl[0], ts = System.currentTimeMillis(),
        )
        if (!RecoveredKeyStore.reproducesAll(rec, btn, ctrl, hop, predict)) {
            return null to "key failed verify"
        }
        return rec to (if (isAbs) "absolute key (epoch $epoch)" else "clone secret")
    }

    /**
     * Crack every fob in [frames] and persist the recovered keys. [onFob] fires per fob for UI
     * progress. Runs the native solver off the main thread; honours [cancel].
     */
    suspend fun crackAll(
        ctx: Context,
        frames: List<FiatCaptures.Frame>,
        cores: Int,
        cancel: () -> Boolean = { false },
        onFob: (index: Int, total: Int, uid: Long, status: String) -> Unit = { _, _, _, _ -> },
    ): BatchResult = withContext(Dispatchers.Default) {
        val groups = frames.groupBy { it.uid and 0xFFFFFFFFL }.toSortedMap()
        val total = groups.size
        val out = ArrayList<FobResult>(total)
        var store = RecoveredKeyStore.load(ctx)
        var index = 0
        for ((uid, fobFrames) in groups) {
            if (cancel()) break
            index++
            onFob(index, total, uid, "cracking…")
            val existing = RecoveredKeyStore.find(store, uid)
            val (rec, detail) = crackFob(existing, uid, fobFrames, cores)
            if (rec != null) {
                store = RecoveredKeyStore.upsert(store, rec)
                RecoveredKeyStore.save(ctx, store)
                out.add(FobResult(uid, true, detail))
            } else {
                out.add(FobResult(uid, false, detail))
            }
            onFob(index, total, uid, detail)
        }
        BatchResult(out)
    }
}
