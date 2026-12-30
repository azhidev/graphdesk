package org.graphdesk.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkspaceNavigationTest {
    @Test
    fun mainDestinationSlidesFollowLogicalOrderInBothLayoutDirections() {
        val order = listOf(
            WorkspaceScreen.Journal,
            WorkspaceScreen.Pages,
            WorkspaceScreen.Tasks,
            WorkspaceScreen.Habits,
            WorkspaceScreen.Time,
        )
        for (fromIndex in order.indices) {
            for (toIndex in order.indices) {
                val from = order[fromIndex]
                val to = order[toIndex]
                if (fromIndex == toIndex) {
                    assertNull(workspaceSlideDirection(from, to, rtl = false))
                    assertNull(workspaceSlideDirection(from, to, rtl = true))
                    continue
                }
                val logical = if (toIndex > fromIndex) 1 else -1
                assertEquals(logical, workspaceSlideDirection(from, to, rtl = false))
                assertEquals(-logical, workspaceSlideDirection(from, to, rtl = true))
            }
        }
    }

    @Test
    fun pushedPagesAndLegacyNotesKeepInstantTransitions() {
        assertNull(workspaceSlideDirection(WorkspaceScreen.Journal, WorkspaceScreen.Page(1, "page"), false))
        assertNull(workspaceSlideDirection(WorkspaceScreen.Page(1, "page"), WorkspaceScreen.Journal, false))
        assertNull(workspaceSlideDirection(WorkspaceScreen.Pages, WorkspaceScreen.LegacyNote("page"), false))
        assertNull(workspaceSlideDirection(WorkspaceScreen.LegacyNote("page"), WorkspaceScreen.Pages, true))
        assertNull(workspaceSlideDirection(WorkspaceScreen.Page(1, "a"), WorkspaceScreen.Page(2, "b"), false))
        assertNull(workspaceSlideDirection(WorkspaceScreen.LegacyNote("a"), WorkspaceScreen.LegacyNote("b"), false))
    }
}
