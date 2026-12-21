package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuckyScriptTest {

    @Test fun cleanScriptHasNoIssues() {
        val issues = DuckyScript.lint("REM test\nDELAY 500\nGUI r\nSTRING notepad\nENTER")
        assertTrue(issues.isEmpty())
    }

    @Test fun unknownCommandFlagged() {
        val issues = DuckyScript.lint("STRING ok\nFOOBAR x\nENTER")
        assertEquals(1, issues.size)
        assertEquals(2, issues[0].line)
    }

    @Test fun delayNeedsNumber() {
        val issues = DuckyScript.lint("DELAY soon")
        assertEquals(1, issues.size)
        assertTrue(issues[0].message.contains("numeric"))
    }

    @Test fun blankLinesIgnoredAndStringTakesAnything() {
        assertTrue(DuckyScript.lint("\nSTRING rm -rf /tmp/x && echo done\n\n").isEmpty())
    }

    @Test fun everySampleLintsClean() {
        DuckyScript.samples.forEach { (name, body) ->
            assertTrue("sample '$name' should lint clean", DuckyScript.lint(body).isEmpty())
        }
    }
}
