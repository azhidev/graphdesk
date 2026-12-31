package org.graphdesk.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceMenuTest {
    @Test fun onlyLongForwardHorizontalSwipesOpenTheDrawer() {
        for (rtl in listOf(false, true)) {
            val forward = if (rtl) -1f else 1f
            assertTrue(opensWorkspaceMenu(56 * forward, 2f, 56f, rtl))
            assertFalse(opensWorkspaceMenu(55 * forward, 0f, 56f, rtl))
            assertFalse(opensWorkspaceMenu(-90 * forward, 0f, 56f, rtl))
            assertFalse(opensWorkspaceMenu(60 * forward, -40f, 56f, rtl))
        }
    }
}
