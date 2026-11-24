package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM unit tests for the pure MITRE ATT&CK coverage map (no Android deps). */
class AttackMapTest {
    @Test fun mapIsNonEmptyWithUniqueRows() {
        assertTrue(AttackMap.techniques.size >= 8)
        val keys = AttackMap.techniques.map { it.id + "|" + it.feature }
        assertEquals(keys.size, keys.distinct().size)
    }

    @Test fun everyRowIsComplete() {
        assertTrue(AttackMap.techniques.all {
            it.id.startsWith("T") && it.name.isNotBlank() && it.tactic.isNotBlank() && it.feature.isNotBlank()
        })
    }

    @Test fun groupsByTactic() {
        val byTactic = AttackMap.byTactic()
        assertEquals(AttackMap.tactics().toSet(), byTactic.keys)
        assertEquals(AttackMap.techniques.size, byTactic.values.sumOf { it.size })
    }

    @Test fun coversBothOffenceAndDefence() {
        // red features map to offensive tactics; blue detectors to a defensive one
        assertTrue(AttackMap.techniques.any { it.feature.contains("Wardrive") || it.feature.contains("Probe") })
        assertTrue(AttackMap.techniques.any { it.tactic.contains("Defen", ignoreCase = true) })
    }
}
