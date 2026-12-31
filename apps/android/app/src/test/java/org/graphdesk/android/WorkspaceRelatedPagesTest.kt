package org.graphdesk.android

import org.graphdesk.ffi.WorkspaceRelatedBlock
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkspaceRelatedPagesTest {
    private fun block(id: String, hasChildren: Boolean = false) =
        WorkspaceRelatedBlock(id, "content $id", null, hasChildren)

    @Test
    fun autoExpandTakesFirstThreeChildBearingRootsInSourceThenRootOrder() {
        val sources = listOf(
            "first" to listOf(block("leaf"), block("a", true), block("b", true)),
            "second" to listOf(block("c", true), block("d", true)),
        )
        assertEquals(
            linkedSetOf("first" to "a", "first" to "b", "second" to "c"),
            relatedAutoExpandIds(sources),
        )
        assertEquals(emptySet<Pair<String, String>>(), relatedAutoExpandIds(sources, limit = 0))
    }

    @Test
    fun blockPreviewUsesFirstNonBlankTrimmedLineAndLeavesBlankEmpty() {
        assertEquals("ریشه", relatedBlockPreview("\n  ریشه \r\n omitted detail"))
        assertEquals("", relatedBlockPreview(" \n\t "))
    }
}
