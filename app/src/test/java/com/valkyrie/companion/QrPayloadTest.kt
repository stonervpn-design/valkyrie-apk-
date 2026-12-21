package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QrPayloadTest {

    @Test fun wifiFormat() {
        assertEquals("WIFI:T:WPA;S:MyNet;P:secret;H:false;;", QrPayload.wifi("MyNet", "secret"))
    }

    @Test fun wifiEscapesSpecials() {
        val s = QrPayload.wifi("Net;1", "a:b;c")
        assertTrue(s.contains("S:Net\\;1"))
        assertTrue(s.contains("P:a\\:b\\;c"))
    }

    @Test fun wifiOpenNetworkIsNopass() {
        assertTrue(QrPayload.wifi("Open", "").contains("T:nopass"))
    }

    @Test fun urlGetsScheme() {
        assertEquals("https://example.com", QrPayload.url("example.com"))
        assertEquals("http://x.io", QrPayload.url("http://x.io"))
    }

    @Test fun smsAndTel() {
        assertEquals("tel:+15551234", QrPayload.tel("+15551234"))
        assertEquals("SMSTO:111:hi", QrPayload.sms("111", "hi"))
    }
}
