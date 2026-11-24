package com.valkyrie.companion

import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure captive-portal HTML builder (no Android deps). */
class CaptivePortalTest {
    @Test fun wifiPageHasAPostFormWithPassword() {
        val h = CaptivePortal.html(CaptivePortal.Template.WIFI, "MyNet")
        assertTrue(h.contains("<form", ignoreCase = true))
        assertTrue(h.contains("method=\"POST\"", ignoreCase = true))
        assertTrue(h.contains("type=\"password\""))
        assertTrue(h.contains("name=\"password\""))
    }

    @Test fun pageShowsTheSsid() {
        assertTrue(CaptivePortal.html(CaptivePortal.Template.WIFI, "Jenny's Home").contains("Jenny"))
    }

    @Test fun ssidIsHtmlEscaped() {
        val h = CaptivePortal.html(CaptivePortal.Template.WIFI, "<script>")
        assertTrue(h.contains("&lt;script&gt;"))
        assertTrue(!h.contains("<script>evil"))
    }

    @Test fun brandedTemplatesCarryTheirBrand() {
        assertTrue(CaptivePortal.html(CaptivePortal.Template.GOOGLE, "x").contains("Google"))
        assertTrue(CaptivePortal.html(CaptivePortal.Template.MICROSOFT, "x").contains("Microsoft"))
    }

    @Test fun everyTemplateProducesAForm() {
        CaptivePortal.templates.forEach { t ->
            assertTrue(CaptivePortal.html(t, "Net").contains("<form", ignoreCase = true))
        }
    }
}
