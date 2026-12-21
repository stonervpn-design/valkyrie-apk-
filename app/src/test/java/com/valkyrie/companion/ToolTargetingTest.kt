package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The tool-targeting map is what turns a target into a filtered set of clickable tool buttons. */
class ToolTargetingTest {

    @Test fun everyMappedIdExistsInToolsRegistry() {
        val known = tools.map { it.id }.toSet()
        val unknown = ToolTargeting.map.keys.filterNot { it in known }
        assertTrue("unknown tool ids in targeting map: $unknown", unknown.isEmpty())
    }

    @Test fun wifiTargetOffersWifiTools() {
        val ids = ToolTargeting.toolsForTarget(TargetType.WIFI).map { it.id }
        assertTrue(ids.containsAll(listOf("valkyriewps", "wpsbrute", "wifiaudit")))
        assertTrue("tagid must not apply to WIFI", "tagid" !in ids)
    }

    @Test fun nfcTargetOffersTagId() {
        assertTrue("tagid" in ToolTargeting.toolsForTarget(TargetType.NFC_UID).map { it.id })
    }

    @Test fun resultPreservesRegistryOrder() {
        val out = ToolTargeting.toolsForTarget(TargetType.WIFI)
        val order = out.map { tools.indexOf(it) }
        assertEquals(order.sorted(), order)
    }

    @Test fun noMatchingToolsReturnsEmpty() {
        // pure helper with an empty map exercises the empty-state branch the Deck renders
        assertTrue(ToolTargeting.toolsFor(TargetType.WIFI, emptyMap(), tools).isEmpty())
    }
}
