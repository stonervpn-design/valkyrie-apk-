package com.valkyrie.companion

/**
 * Builds the standard data strings encoded by QR codes (Wi-Fi join, URL, mailto, tel, SMS, text).
 * Pure/testable. The string is what a QR encodes — paste into any QR generator, print, or serve.
 * (Rendering the matrix on-device would need a QR library; not added to keep the build dependency-free.)
 */
object QrPayload {
    enum class Kind { WIFI, URL, MAILTO, TEL, SMS, TEXT }

    private fun escWifi(s: String): String =
        s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:").replace("\"", "\\\"")

    fun wifi(ssid: String, password: String, auth: String = "WPA", hidden: Boolean = false): String {
        val a = if (password.isBlank()) "nopass" else auth
        return "WIFI:T:$a;S:${escWifi(ssid)};P:${escWifi(password)};H:$hidden;;"
    }

    fun url(u: String): String = if (u.contains("://")) u else "https://$u"
    fun mailto(addr: String, subject: String = "", body: String = ""): String {
        val q = buildList { if (subject.isNotBlank()) add("subject=${enc(subject)}"); if (body.isNotBlank()) add("body=${enc(body)}") }
        return "mailto:$addr" + if (q.isEmpty()) "" else "?" + q.joinToString("&")
    }
    fun tel(number: String): String = "tel:$number"
    fun sms(number: String, body: String = ""): String = "SMSTO:$number:${body}"

    private fun enc(s: String) = s.replace(" ", "%20").replace("&", "%26")
}
