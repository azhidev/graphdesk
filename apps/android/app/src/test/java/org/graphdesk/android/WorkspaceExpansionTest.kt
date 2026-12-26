package org.graphdesk.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceExpansionTest {
    @Test
    fun collapsedBlocksPersistByGraphAndBlockAcrossStoreInstances() {
        val store = MapExpansionKeyValueStore()
        val first = WorkspaceExpansionPreferences(store)
        val blockIds = setOf("root", "child", "nested")
        assertTrue(first.collapsed("graph-a", blockIds).isEmpty())

        first.setCollapsed("graph-a", "root", true)
        first.setCollapsed("graph-a", "nested", true)
        // A second instance over the same backing store simulates app restart.
        val restarted = WorkspaceExpansionPreferences(store)
        assertEquals(setOf("root", "nested"), restarted.collapsed("graph-a", blockIds))
        // Navigating to another section/page only sees state for its own block IDs.
        assertEquals(setOf("nested"), restarted.collapsed("graph-a", setOf("child", "nested")))
    }

    @Test
    fun graphsAreIsolatedAndExplicitExpansionOverridesAutoExpansion() {
        val store = MapExpansionKeyValueStore()
        val prefs = WorkspaceExpansionPreferences(store)
        prefs.setCollapsed("graph-a", "block", true)
        prefs.setCollapsed("graph-b", "block", true)
        assertTrue(prefs.collapsed("graph-a", listOf("block")).contains("block"))
        assertTrue(prefs.collapsed("graph-b", listOf("block")).contains("block"))

        // Effective auto-expansion persists an explicit expanded value so a
        // focused row is not recreated hidden after navigation or cold start.
        prefs.setCollapsed("graph-a", "block", false)
        assertFalse(prefs.collapsed("graph-a", listOf("block")).contains("block"))
        assertTrue(WorkspaceExpansionPreferences(store).collapsed("graph-b", listOf("block")).contains("block"))
        assertTrue(WorkspaceExpansionPreferences(store).collapsed("graph-a", listOf("block")).isEmpty())
    }

    @Test
    fun unrelatedStoredKeysAndMissingStoreEntriesKeepDefaultExpandedState() {
        val store = MapExpansionKeyValueStore(mapOf("graph-a/other" to "1", "graph-b/block" to "1"))
        val prefs = WorkspaceExpansionPreferences(store)
        assertTrue(prefs.collapsed("graph-a", listOf("block")).isEmpty())
        assertEquals(setOf("block"), prefs.collapsed("graph-b", listOf("block")))
        // Storing an explicit expanded state is distinct from an unseen block.
        prefs.setCollapsed("graph-a", "block", false)
        assertTrue(store.snapshot().containsKey("graph-a/block"))
        assertTrue(prefs.collapsed("graph-a", listOf("block")).isEmpty())
    }
}
