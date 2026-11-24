package com.valkyrie.companion

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Red-team phone-side wardrive. Pure aggregation + export — no Android deps, unit-tested. The screen
 * pairs each AP the BFFB reports (via [Marauder.parseAp]) with the phone's own GPS fix and folds it
 * in here. Unlike the board's on-SD `wardrive`, this builds a live map/list on the phone and exports
 * without pulling the SD.
 *
 * Each BSSID is one [Spot]; the location kept is the GPS of the STRONGEST sighting (strongest RSSI ≈
 * closest pass ≈ best position estimate for the AP). Export is standard WiGLE "pre-SQL" CSV (import
 * at wigle.net) and KML (open in any map).
 */
object Wardrive {
    data class Spot(
        val bssid: String,
        val ssid: String,
        val channel: Int,
        val band: BandScan.Band,
        val bestRssi: Int,
        val lat: Double,
        val lon: Double,
        val firstMs: Long,
        val lastMs: Long,
        val count: Int,
    )

    /** Fold one GPS-tagged AP sighting into [into] (keyed by lowercased BSSID). */
    fun merge(
        into: MutableMap<String, Spot>,
        bssid: String, ssid: String, channel: Int, band: BandScan.Band,
        rssi: Int, lat: Double, lon: Double, tMs: Long,
    ) {
        val key = bssid.lowercase()
        val cur = into[key]
        if (cur == null) {
            into[key] = Spot(bssid, ssid, channel, band, rssi, lat, lon, tMs, tMs, 1)
            return
        }
        val stronger = rssi > cur.bestRssi
        into[key] = cur.copy(
            ssid = if (cur.ssid.isBlank() && ssid.isNotBlank()) ssid else cur.ssid,
            channel = if (stronger) channel else cur.channel,
            band = if (stronger) band else cur.band,
            bestRssi = if (stronger) rssi else cur.bestRssi,
            lat = if (stronger) lat else cur.lat,
            lon = if (stronger) lon else cur.lon,
            firstMs = minOf(cur.firstMs, tMs),
            lastMs = maxOf(cur.lastMs, tMs),
            count = cur.count + 1,
        )
    }

    private fun utcFmt() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    fun fmtTime(ms: Long): String = utcFmt().format(Date(ms))

    private fun csvField(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    /** WiGLE pre-SQL CSV. AuthMode is left empty ([]) — the board's scan doesn't report it. */
    fun wigleCsv(spots: Collection<Spot>, appRelease: String): String {
        val sb = StringBuilder()
        sb.append("WigleWifi-1.4,appRelease=").append(appRelease)
            .append(",model=Android,release=0,device=Valkyrie,display=Valkyrie,board=Valkyrie,brand=Valkyrie\n")
        sb.append("MAC,SSID,AuthMode,FirstSeen,Channel,RSSI,CurrentLatitude,CurrentLongitude,AltitudeMeters,AccuracyMeters,Type\n")
        for (s in spots) {
            sb.append(s.bssid).append(',')
                .append(csvField(s.ssid)).append(',')
                .append("[],")
                .append(fmtTime(s.firstMs)).append(',')
                .append(s.channel).append(',')
                .append(s.bestRssi).append(',')
                .append(s.lat).append(',')
                .append(s.lon).append(',')
                .append("0,0,WIFI\n")
        }
        return sb.toString()
    }

    /** KML with one pin per AP. */
    fun kml(spots: Collection<Spot>): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document><name>Valkyrie Wardrive</name>\n")
        for (s in spots) {
            val name = if (s.ssid.isBlank()) "(hidden)" else s.ssid
            sb.append("<Placemark><name>").append(xml(name)).append("</name>")
                .append("<description>").append(xml("${s.bssid} · ch ${s.channel} · ${s.bestRssi} dBm")).append("</description>")
                .append("<Point><coordinates>").append(s.lon).append(',').append(s.lat).append(",0</coordinates></Point>")
                .append("</Placemark>\n")
        }
        sb.append("</Document></kml>\n")
        return sb.toString()
    }

    private fun xml(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
