package org.graphdesk.android

import org.graphdesk.ffi.JournalTaskState
import org.graphdesk.ffi.WorkspaceBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalTasksTest {
    private fun swipe() = JournalSwipeTracker(reveal = 11f, indent = 36f, preview = 104f, arm = 144f)

    @Test
    fun swipeWaitsForAnArmedReleaseAndCancelsOnRetractionOrPointerCancellation() {
        val tracker = swipe()
        val preview = tracker.update(110f)
        assertEquals(JournalSwipeStage.TaskPreview, preview?.stage)
        assertNull(tracker.release(110f, preview))
        val armed = tracker.update(150f)
        assertEquals(JournalSwipeStage.TaskArmed, armed?.stage)
        assertEquals(armed, tracker.release(150f, armed))
        assertNull(tracker.release(null, armed))
        val retracted = tracker.update(40f)
        assertEquals(JournalSwipeStage.TaskPreview, retracted?.stage)
        assertNull(tracker.release(40f, retracted))
        assertNull(tracker.release(-155f, armed))
        assertNull(tracker.release(2f, armed))
        val indent = swipe()
        assertEquals(JournalSwipeStage.Indent, indent.release(45f, indent.update(45f))?.stage)
    }

    @Test
    fun taskSwipeFollowsPhysicalReadingDirectionWhileNestingMirrors() {
        for ((rtl, delta, task) in listOf(
            Triple(false, 150f, JournalTaskState.TODO),
            Triple(false, -150f, JournalTaskState.DONE),
            Triple(true, 150f, JournalTaskState.DONE),
            Triple(true, -150f, JournalTaskState.TODO),
        )) {
            val tracker = swipe()
            val armed = tracker.update(delta)
            assertEquals(task, tracker.release(delta, armed)?.taskState(rtl))
            assertEquals(task, tracker.update(delta / 2)?.taskState(rtl))
            val indent = swipe().update(delta * 0.3f)!!
            assertNull(indent.taskState(rtl))
            assertEquals(delta > 0, indent.increasesIndent(rtl = false))
            assertEquals(delta < 0, indent.increasesIndent(rtl = true))
        }
    }

    @Test
    fun filterKeepsTheAncestryOfAnActiveChildAndCanShowAllAgain() {
        fun row(id: String, parent: String? = null, status: String? = null) =
            WorkspaceBlock(id, parent, id, 0, emptyList(), status, null, null)
        val all = listOf(row("parent", status = "done"), row("path", "parent", "done"), row("active", "path", "todo"),
            row("finished", "parent", "done"), row("other", status = "done"), row("note"))
        assertEquals(listOf("parent", "path", "active", "note"), journalWithoutCompleted(all).map { it.id })
        assertEquals(listOf("parent", "path", "active", "other", "note"), journalWithoutCompleted(all, focused = "other").map { it.id })
        assertEquals(listOf("parent", "path", "active", "finished", "other", "note"), all.map { it.id })
    }

    @Test
    fun projectionsKeepOnlyMatchingTasksAndReadOnlyContextInOriginalOrder() {
        fun row(id: String, parent: String? = null, status: String? = null) =
            WorkspaceBlock(id, parent, id, 0, emptyList(), status, null, null)
        val input = listOf(row("note"), row("done", "note", "done"), row("open", "done", "todo"),
            row("private-note"), row("future", status = "waiting"), row("other-done", status = "done"))
        val tasks = journalProject(input, JournalFilter(JournalTaskFilter.Tasks), emptySet())
        assertEquals(input - input[3], tasks.blocks)
        assertEquals(setOf("note"), tasks.context)
        val open = journalProject(input, JournalFilter(JournalTaskFilter.Open), emptySet())
        assertEquals(listOf(input[0], input[1], input[2], input[4]), open.blocks)
        assertEquals(setOf("note", "done"), open.context)
        val editing = journalProject(input, JournalFilter(JournalTaskFilter.Tasks, true), setOf("private-note"))
        assertEquals(input.dropLast(1), editing.blocks)
        assertEquals(setOf("note", "done"), editing.context)
        assertEquals(JournalProjection(input, emptySet()), journalProject(input, JournalFilter(), emptySet()))
    }

    @Test
    fun todoSwipeTogglesMembershipWhileDoneSwipeStillMarksDone() {
        assertEquals("todo", JournalTaskState.TODO.swipedStatus(null))
        assertNull(JournalTaskState.TODO.swipedStatus("todo"))
        assertNull(JournalTaskState.TODO.swipedStatus("done"))
        assertEquals("done", JournalTaskState.DONE.swipedStatus(null))
        assertEquals("done", JournalTaskState.DONE.swipedStatus("todo"))
        assertEquals("done", JournalTaskState.DONE.swipedStatus("done"))
    }

    @Test
    fun indentSwipeIsActionableOnlyWhenTheCurrentSelectionCanMoveThatWay() {
        val indent = JournalSwipe(right = true, stage = JournalSwipeStage.Indent)
        assertTrue(journalSwipeActionable(indent, rtl = false, canMoveIndent = { it }, canAssignTask = false, currentTask = null))
        assertFalse(journalSwipeActionable(indent, rtl = true, canMoveIndent = { it }, canAssignTask = false, currentTask = null))
        assertFalse(journalSwipeActionable(indent, rtl = false, canMoveIndent = { false }, canAssignTask = true, currentTask = "todo"))
        assertFalse(journalSwipeActionable(indent.copy(stage = JournalSwipeStage.Reveal), rtl = false, canMoveIndent = { it }, canAssignTask = true, currentTask = null))
        assertFalse(journalSwipeActionable(null, rtl = false, canMoveIndent = { it }, canAssignTask = true, currentTask = null))
    }

    @Test
    fun taskSwipeIsActionableOnlyWhenArmedAndChangingStoredState() {
        val done = JournalSwipe(right = false, stage = JournalSwipeStage.TaskArmed)
        assertFalse(journalSwipeActionable(done.copy(stage = JournalSwipeStage.TaskPreview), rtl = false, canMoveIndent = { false }, canAssignTask = true, currentTask = "todo"))
        assertTrue(journalSwipeActionable(done, rtl = false, canMoveIndent = { false }, canAssignTask = true, currentTask = "todo"))
        assertFalse(journalSwipeActionable(done, rtl = false, canMoveIndent = { false }, canAssignTask = true, currentTask = "done"))
        assertFalse(journalSwipeActionable(done, rtl = false, canMoveIndent = { false }, canAssignTask = false, currentTask = "todo"))
        val todo = JournalSwipe(right = true, stage = JournalSwipeStage.TaskArmed)
        assertTrue(journalSwipeActionable(todo, rtl = false, canMoveIndent = { false }, canAssignTask = true, currentTask = "done"))
    }

    @Test
    fun swipeHapticFiresOnceWhenActionableAndRearmsAfterRetraction() {
        assertFalse(journalSwipeHaptic(armed = false, actionable = false))
        assertTrue(journalSwipeHaptic(armed = false, actionable = true))
        assertFalse(journalSwipeHaptic(armed = true, actionable = true))
        assertFalse(journalSwipeHaptic(armed = true, actionable = false))
        assertTrue(journalSwipeHaptic(armed = false, actionable = true))
    }
}
