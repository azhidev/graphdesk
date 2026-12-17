package org.graphdesk.android

import org.graphdesk.ffi.JournalTaskState
import org.graphdesk.ffi.WorkspaceBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun taskDirectionsMirrorBetweenRtlAndLtr() {
        val right = swipe().update(150f)!!
        val left = swipe().update(-150f)!!
        assertEquals(JournalTaskState.TODO, right.taskState(rtl = false))
        assertEquals(JournalTaskState.DONE, left.taskState(rtl = false))
        assertEquals(JournalTaskState.DONE, right.taskState(rtl = true))
        assertEquals(JournalTaskState.TODO, left.taskState(rtl = true))
    }

    @Test
    fun filterKeepsTheAncestryOfAnActiveChildAndCanShowAllAgain() {
        fun row(id: String, parent: String? = null, status: String? = null) =
            WorkspaceBlock(id, parent, id, 0, emptyList(), status, null)
        val all = listOf(row("parent", status = "done"), row("path", "parent", "done"), row("active", "path", "todo"),
            row("finished", "parent", "done"), row("other", status = "done"), row("note"))
        assertEquals(listOf("parent", "path", "active", "note"), journalWithoutCompleted(all).map { it.id })
        assertEquals(listOf("parent", "path", "active", "other", "note"), journalWithoutCompleted(all, focused = "other").map { it.id })
        assertEquals(listOf("parent", "path", "active", "finished", "other", "note"), all.map { it.id })
    }
}
