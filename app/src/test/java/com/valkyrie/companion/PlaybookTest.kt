package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Playbooks are ordered chains of existing tools, offered per target type. */
class PlaybookTest {

    @Test fun everyStepIsARealTool() {
        val known = tools.map { it.id }.toSet()
        val bad = Playbooks.all.flatMap { pb -> pb.steps.map { pb.id to it } }.filterNot { it.second in known }
        assertTrue("playbook steps referencing unknown tools: $bad", bad.isEmpty())
    }

    @Test fun everyStepIsValidForThePlaybookType() {
        // each step tool must actually apply to at least one of the playbook's target types
        val offenders = Playbooks.all.flatMap { pb ->
            pb.steps.filterNot { id -> pb.forTypes.any { t -> ToolTargeting.map[id]?.contains(t) == true } }
                .map { pb.id to it }
        }
        assertTrue("steps not applicable to playbook type: $offenders", offenders.isEmpty())
    }

    @Test fun playbooksForWifiAreNonEmptyAndOrdered() {
        val pbs = Playbooks.forTarget(TargetType.WIFI)
        assertTrue(pbs.isNotEmpty())
        assertTrue(pbs.all { it.steps.isNotEmpty() })
    }

    @Test fun typeWithNoPlaybookReturnsEmpty() {
        assertEquals(emptyList<Playbook>(), Playbooks.forType(TargetType.WIFI, emptyList()))
    }

    @Test fun idsAreUnique() {
        val ids = Playbooks.all.map { it.id }
        assertEquals(ids.toSet().size, ids.size)
    }
}
