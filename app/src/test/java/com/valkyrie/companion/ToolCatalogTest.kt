package com.valkyrie.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the Tools catalog, which is maintained as three parallel structures (the [tools] metadata
 * list, the [groups] membership list, and [NhGroupIds]). Adding a tool means editing each, and a
 * missed edit is a silent bug: an orphan tool never appears on the grid, a group id with no tool
 * renders a blank/crashing tile, and a NetHunter-set drift leaks a tool into the public build. These
 * tests fail loudly the moment the three structures disagree.
 */
class ToolCatalogTest {

    private val ids = tools.map { it.id }

    @Test fun toolIdsAreUnique() {
        val dups = ids.groupingBy { it }.eachCount().filter { it.value > 1 }.keys
        assertEquals("duplicate tool ids", emptySet<String>(), dups)
    }

    @Test fun everyGroupIdExistsInTools() {
        val known = ids.toSet()
        val missing = groups.flatMap { it.ids }.filterNot { it in known }.toSet()
        assertEquals("group ids with no Tool entry", emptySet<String>(), missing)
    }

    @Test fun everyToolBelongsToExactlyOneGroup() {
        val grouped = groups.flatMap { it.ids }
        val counts = grouped.groupingBy { it }.eachCount()
        // no tool listed in two groups
        assertEquals("tools in more than one group", emptyMap<String, Int>(), counts.filter { it.value > 1 })
        // no tool missing from every group (would never render on the grid)
        val orphans = ids.filterNot { it in counts }.toSet()
        assertEquals("tools in no group (never shown)", emptySet<String>(), orphans)
    }

    @Test fun netHunterSetMatchesNetHunterGroups() {
        val fromGroups = groups.filter { it.name.startsWith("NetHunter") }.flatMap { it.ids }.toSet()
        assertEquals("NhGroupIds must equal the union of the NetHunter groups", fromGroups, NhGroupIds)
    }

    @Test fun everyToolHasAnAccentColour() {
        val missing = ids.filterNot { toolAccentById.containsKey(it) }.toSet()
        assertEquals("tools with no accent colour", emptySet<String>(), missing)
    }

    @Test fun everyToolHasNonBlankNameAndDesc() {
        val bad = tools.filter { it.name.isBlank() || it.desc.isBlank() }.map { it.id }.toSet()
        assertTrue("tools with blank name/desc: $bad", bad.isEmpty())
    }
}
