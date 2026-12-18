package com.valkyrie.companion

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reverse-shell / fetch-exec payload templates. Authorised red-team use. Pure string generation. */
class PayloadGenTest {

    @Test fun everyTypeSubstitutesHostAndPort() {
        for (t in PayloadType.entries) {
            val out = PayloadGen.generate(t, "10.0.0.9", 4444)
            assertTrue("$t keeps placeholder LHOST", !out.contains("LHOST"))
            assertFalse("$t keeps placeholder LPORT", out.contains("LPORT"))
            assertTrue("$t missing host", out.contains("10.0.0.9"))
            assertTrue("$t missing port", out.contains("4444"))
        }
    }

    @Test fun bashShapeIsRecognisable() {
        val out = PayloadGen.generate(PayloadType.BASH_TCP, "1.2.3.4", 9001)
        assertTrue(out.contains("/dev/tcp/1.2.3.4/9001"))
    }

    @Test fun fetchExecReferencesServePath() {
        val out = PayloadGen.generate(PayloadType.CURL_EXEC, "1.2.3.4", 8080)
        assertTrue(out.contains("http://1.2.3.4:8080/"))
    }
}
