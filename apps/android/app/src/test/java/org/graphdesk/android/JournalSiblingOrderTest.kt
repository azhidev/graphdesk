package org.graphdesk.android

import org.graphdesk.ffi.JournalDropPlacement.*
import org.graphdesk.ffi.WorkspaceBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JournalSiblingOrderTest {
    private fun block(id: String, parent: String? = null) = WorkspaceBlock(id, parent, id, 0, emptyList(), null, null, null)
    private val blocks = listOf(block("A"), block("B"), block("C"), block("D"), block("E"))

    @Test
    fun groupUsesSiblingOrderAndCanMoveToBottomEvenWithNoncontiguousSelection() {
        val order = JournalSiblingOrder(blocks, linkedSetOf("D", "B"))
        assertEquals(JournalSiblingMove(listOf("B", "D"), null), order.move(JournalMove.Bottom))
        assertEquals(JournalSiblingMove(listOf("B", "D"), "A"), order.move(JournalMove.First))
    }

    @Test
    fun keyboardMoveNoOpsHaveClearBoundaries() {
        val first = JournalSiblingOrder(blocks, setOf("A"))
        assertNull(first.move(JournalMove.Up))
        assertNull(first.move(JournalMove.First))
        assertEquals(JournalSiblingMove(listOf("A"), "C"), first.move(JournalMove.Down))
        val last = JournalSiblingOrder(blocks, setOf("E"))
        assertNull(last.move(JournalMove.Down))
        assertNull(last.move(JournalMove.Bottom))
    }

    @Test
    fun nestedGroupsOnlyMoveInsideTheirOwnSiblingSet() {
        val tree = listOf(block("A"), block("B"), block("x", "A"), block("y", "A"), block("z", "B"))
        val order = JournalSiblingOrder(tree, setOf("x"))
        assertEquals(JournalSiblingMove(listOf("x"), null), order.move(JournalMove.Down))
        assertNull(JournalSiblingOrder(tree, setOf("x", "z")).move(JournalMove.Bottom))
    }

    @Test
    fun dragUsesVisibleRootsAcrossParentsAndAnchorsTheLineAtTheDestination() {
        val tree = listOf(block("A"), block("x", "A"), block("nested", "x"), block("B"), block("y", "B"),
            block("C"), block("existing", "C"), block("deep", "existing"), block("D"))
        val drag = JournalDragPlan(tree, linkedSetOf("y", "nested", "x"))
        assertEquals(listOf("x", "y"), drag.rootIds)
        assertEquals(JournalTreeDrop("C", BEFORE, "C", 0), drag.drop("C", journalDropPlacement(0.1f)))
        assertEquals(JournalTreeDrop("C", INSIDE, "deep", 1), drag.drop("C", journalDropPlacement(0.5f)))
        assertEquals(JournalTreeDrop("C", AFTER_SUBTREE, "deep", 0), drag.drop("C", journalDropPlacement(0.9f)))
        assertEquals(JournalTreeDrop("existing", INSIDE, "deep", 2), drag.drop("existing", INSIDE))
        for (blocked in listOf("x", "nested", "y", "another day")) {
            assertNull(drag.drop(blocked, INSIDE))
        }
    }
}
