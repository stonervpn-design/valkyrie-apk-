package com.valkyrie.companion

/**
 * SSID packs for the beacon/probe/karma flood — 1000 distinct names per pack (5000 total), generated
 * procedurally from themed word pools + templates. All names are original / generic (no copyrighted
 * text or lyrics). Each name is kept ≤ 32 chars (the 802.11 SSID limit the attack enforces). Built
 * lazily once and cached.
 */
object SsidPresets {
    data class Pack(val name: String, val ssids: List<String>)

    private const val PER = 1000
    private const val MAX = 32

    val packs: List<Pack> by lazy {
        listOf(
            Pack("WiFi puns", gen(::puns)),
            Pack("Decoys", gen(::decoys)),
            Pack("Spooky", gen(::spooky)),
            Pack("Hype", gen(::hype)),
            Pack("Flood", (1..PER).map { "Valkyrie-Net-%04d".format(it) }),
        )
    }

    /** Collect distinct valid (≤MAX char) names until PER; pad deterministically if templates fall short. */
    private fun gen(make: () -> Sequence<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (s in make()) {
            val t = s.trim()
            if (t.length in 1..MAX) out.add(t)
            if (out.size >= PER) break
        }
        var i = 1
        while (out.size < PER) { out.add("Net-%04d".format(i)); i++ }
        return out.toList().take(PER)
    }

    // spread pool index across i so successive names vary (coprime multipliers)
    private fun <T> pick(pool: List<T>, i: Int, salt: Int): T =
        pool[(((i * 2654435761L + salt * 40503L) % pool.size + pool.size) % pool.size).toInt()]

    private fun hex4(i: Int): String = "%04X".format(((i * 2246822519L) and 0xFFFF).toInt())

    // ---------------- WiFi puns ----------------
    private fun puns() = sequence {
        val adj = listOf("Angry","Lazy","Sneaky","Silent","Mighty","Broken","Secret","Haunted","Turbo","Rogue",
            "Lonely","Hidden","Loud","Fuzzy","Spicy","Cursed","Royal","Dark","Sleepy","Grumpy","Shiny","Rusty",
            "Jolly","Frosty","Electric","Cosmic","Feral","Quantum","Wireless","Dial-Up","Buffering","Laggy")
        val netn = listOf("LAN","WAN","Router","Modem","Packet","Signal","Byte","Node","Subnet","Gateway",
            "Firewall","Hotspot","Ethernet","Ping","Proxy","Server","Cable","Antenna","Bandwidth","Port",
            "Bit","Octet","Uplink","Downlink","Beacon","Frame","Socket","Kernel","Daemon","Cache")
        val name = listOf("Bill","Bob","Steve","Karen","Dave","Greg","Nancy","Kevin","Linda","Chad","Gary",
            "Susan","Hank","Pam","Walt","Rick","Morty","Doug","Deb","Stan","Roger","Marge","Carl","Jerry",
            "Ned","Ron","Liz","Moe","Ash","Gus")
        val verb = listOf("Surfing","Buffering","Loading","Streaming","Lagging","Crashing","Rebooting","Pinging",
            "Routing","Hopping","Sniffing","Spoofing","Jamming","Scanning")
        for (i in 0 until 1200) {
            yield("${pick(adj,i,1)} ${pick(netn,i,2)}")
            yield("Get Off My ${pick(netn,i,3)}")
            yield("${pick(name,i,4)}'s Hotspot")
            yield("The ${pick(adj,i,5)} ${pick(netn,i,6)}")
            yield("WiFi ${pick(verb,i,7)}")
            yield("${pick(name,i,8)} the WiFi Guy")
            yield("Area ${51 + (i % 900)} WiFi")
            yield("${pick(netn,i,9)} Me Maybe")
            yield("No ${pick(netn,i,10)} For You")
            yield("${pick(adj,i,11)}-Fi")
        }
    }

    // ---------------- Decoys (realistic-looking) ----------------
    private fun decoys() = sequence {
        val brand = listOf("Home","Office","Guest","WiFi","NETGEAR","Linksys","Belkin","Router","AP","Hub",
            "DIRECT","Network","WLAN","Internet","MyWiFi","HomeNet","FreeWiFi","Public","SetupAP","dlink",
            "Repeater","Extender","Mesh","Fibre","Broadband")
        val sep = listOf("-","_","","")
        val venue = listOf("Cafe","Hotel","Airport","Library","Mall","Clinic","Gym","Diner","Pub","Lounge",
            "Station","Lobby","Office","Clinic","Studio","Garage","Market","Terminal","Hostel","Bar")
        val city = listOf("Downtown","Central","North","South","East","West","City","Metro","Uptown","Harbor",
            "Plaza","Park","Grand","Riverside","Lakeside")
        for (i in 0 until 1600) {
            yield("${pick(brand,i,1)}${pick(sep,i,2)}${hex4(i)}")
            yield("${pick(venue,i,3)} WiFi")
            yield("${pick(venue,i,4)}-Guest")
            yield("${pick(brand,i,5)}${pick(sep,i,6)}${1000 + (i % 9000)}")
            yield("${pick(city,i,7)} Free WiFi")
            yield("${pick(brand,i,8)}_5G${pick(sep,i,9)}${hex4(i + 7)}")
            yield("${pick(venue,i,10)} Free WiFi")
        }
    }

    // ---------------- Spooky (surveillance-flavoured) ----------------
    private fun spooky() = sequence {
        val agency = listOf("FBI","NSA","CIA","DEA","GCHQ","Surveillance","Monitoring","Recon","Interpol",
            "Homeland","Watchtower","Oversight","Signals","Agency","Division")
        val unit = listOf("Van","Unit","Post","Node","Array","Relay","Field Office","Watch","Outpost","Cell",
            "Listening Post","Station","Collector")
        val name = listOf("Dave","Sam","Alex","Jordan","Casey","Riley","Jamie","Morgan","Taylor","Quinn")
        for (i in 0 until 1800) {
            yield("${pick(agency,i,1)} ${pick(unit,i,2)} #${i % 900}")
            yield("We Are Watching You")
            yield("You Are Being Recorded")
            yield("This Network Is Monitored")
            yield("Do Not Connect")
            yield("Device #${i % 9000} Flagged")
            yield("Smile, You're On Camera")
            yield("Your Data Belongs To Us")
            yield("Hello ${pick(name,i,3)}, We See You")
            yield("Tracking Node ${hex4(i)}")
            yield("Signal Intercept ${i % 9000}")
            yield("Quiet, They Can Hear")
        }
    }

    // ---------------- Hype ----------------
    private fun hype() = sequence {
        val verb = listOf("RUN","TURN","LOCK","LEVEL","POWER","CHARGE","PUSH","RISE","GRIND","WIN","RALLY",
            "STORM","BLAST","SEND","LIGHT","FIRE","CRANK","RAMP","AMP","CHASE")
        val tail = listOf("IT UP","IT DOWN","IT ON","UP","OUT","ON","HARDER","FASTER","HIGHER","AGAIN")
        val adj = listOf("FULL","NO","ALL","MAX","PURE","RAW","TOTAL","PRIME","PEAK","ELITE","NEXT","DOUBLE")
        val noun = listOf("SEND","BRAKES","GAS","POWER","GRIND","SMOKE","FIRE","THUNDER","ENERGY","FORCE",
            "HEAT","VOLTAGE","MOMENTUM","OVERDRIVE","LIMITS")
        for (i in 0 until 1800) {
            yield("${pick(verb,i,1)} ${pick(tail,i,2)}")
            yield("${pick(adj,i,3)} ${pick(noun,i,4)}")
            yield("${pick(verb,i,5)} IT ${pick(tail,i,6)}")
            yield("GAME ${listOf("ON","OVER","TIME","FACE").let { it[i % it.size] }}")
            yield("LIGHTS ${listOf("OUT","ON","UP").let { it[i % it.size] }}")
            yield("LET IT ${listOf("RIP","FLY","GO","BURN").let { it[i % it.size] }}")
            yield("${pick(adj,i,7)} ${pick(adj,i,8)} ${pick(noun,i,9)}")
            yield("NO ${pick(noun,i,10)} NO GLORY")
        }
    }
}
