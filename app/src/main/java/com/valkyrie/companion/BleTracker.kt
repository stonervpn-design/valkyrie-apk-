package com.valkyrie.companion

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Blue-team BLE "is something following me" detector. Pure logic over timestamped BLE sightings —
 * no Android deps, unit-tested. The phone's BLE scanner feeds [Sighting]s (optionally GPS-tagged);
 * [followers] flags devices that behave like a personal tracker:
 *
 *   - a KNOWN tracker (AirTag / FindMy, Tile, Samsung SmartTag, Chipolo) that persists near you, or
 *   - an UNKNOWN device that has stayed with you while you physically moved a meaningful distance.
 *
 * This surfaces *candidates* — your own AirPods/Tile show up too — so the UI presents them for the
 * user to judge rather than asserting a device is hostile. Signatures are the publicly documented
 * BLE company IDs / 16-bit service UUIDs for each product family.
 */
object BleTracker {
    enum class TrackerType { APPLE_FINDMY, TILE, SMARTTAG, CHIPOLO, NONE }

    /** [serviceUuids] normalised lowercase (16-bit short form where known, e.g. "feed"); [manufacturerIds]
     *  are BLE company identifiers (e.g. 0x004C Apple). [lat]/[lon] null when no GPS fix was available. */
    data class Sighting(
        val addr: String,
        val name: String?,
        val serviceUuids: List<String>,
        val manufacturerIds: List<Int>,
        val rssi: Int,
        val tMs: Long,
        val lat: Double?,
        val lon: Double?,
    )

    data class Follower(
        val addr: String,
        val type: TrackerType,
        val name: String?,
        val firstMs: Long,
        val lastMs: Long,
        val sightings: Int,
        val movedMeters: Double,
        val minRssi: Int,
        val maxRssi: Int,
        val known: Boolean,
    ) {
        val persistMs: Long get() = lastMs - firstMs
    }

    /** Classify a sighting by its advertised signatures. First match wins. */
    fun classify(s: Sighting): TrackerType {
        val u = s.serviceUuids.map { it.lowercase() }
        val m = s.manufacturerIds
        return when {
            0x004C in m -> TrackerType.APPLE_FINDMY
            u.any { it == "feed" || it == "feec" } -> TrackerType.TILE
            0x0075 in m || u.any { it == "fd5a" } -> TrackerType.SMARTTAG
            u.any { it == "fef3" } -> TrackerType.CHIPOLO
            else -> TrackerType.NONE
        }
    }

    /** Great-circle distance in metres between two lat/lon points. */
    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return r * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    /**
     * Flag follower candidates from a batch of sightings.
     * @param minPersistMs  minimum first→last span before a device is even considered.
     * @param minMoveMeters how far you must have moved while still seeing an *unknown* device.
     * Known trackers qualify on persistence alone; unknowns must also have moved with you.
     * Sorted known-first, then by distance moved, then by how long it stuck around.
     */
    fun followers(all: List<Sighting>, minPersistMs: Long, minMoveMeters: Double): List<Follower> {
        return all.groupBy { it.addr }.mapNotNull { (addr, raw) ->
            val sorted = raw.sortedBy { it.tMs }
            val persist = sorted.last().tMs - sorted.first().tMs
            if (persist < minPersistMs) return@mapNotNull null
            val type = sorted.map(::classify).firstOrNull { it != TrackerType.NONE } ?: TrackerType.NONE
            val known = type != TrackerType.NONE
            val gps = sorted.filter { it.lat != null && it.lon != null }
            var moved = 0.0
            for (i in gps.indices) for (j in i + 1 until gps.size) {
                moved = maxOf(moved, haversineMeters(gps[i].lat!!, gps[i].lon!!, gps[j].lat!!, gps[j].lon!!))
            }
            val isFollower = (known) || (moved >= minMoveMeters)
            if (!isFollower) return@mapNotNull null
            Follower(
                addr = addr,
                type = type,
                name = sorted.mapNotNull { it.name }.lastOrNull(),
                firstMs = sorted.first().tMs,
                lastMs = sorted.last().tMs,
                sightings = sorted.size,
                movedMeters = moved,
                minRssi = sorted.minOf { it.rssi },
                maxRssi = sorted.maxOf { it.rssi },
                known = known,
            )
        }.sortedWith(
            compareByDescending<Follower> { it.known }
                .thenByDescending { it.movedMeters }
                .thenByDescending { it.persistMs },
        )
    }

    /** Human label for a tracker type. */
    fun typeName(t: TrackerType): String = when (t) {
        TrackerType.APPLE_FINDMY -> "Apple Find My / AirTag"
        TrackerType.TILE -> "Tile"
        TrackerType.SMARTTAG -> "Samsung SmartTag"
        TrackerType.CHIPOLO -> "Chipolo"
        TrackerType.NONE -> "Unknown device"
    }
}
