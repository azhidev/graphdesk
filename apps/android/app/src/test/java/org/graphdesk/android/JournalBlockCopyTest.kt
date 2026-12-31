package org.graphdesk.android

import org.junit.Assert.assertEquals
import org.junit.Test

class JournalBlockCopyTest {
    private val rows = listOf(
        JournalCopyRow("root", 0, "Root"),
        JournalCopyRow("child", 1, "Child\nSecond line"),
        JournalCopyRow("grand", 2, "Grand"),
        JournalCopyRow("private-child", 1, "Not selected"),
        JournalCopyRow("other", 0, "Other"),
        JournalCopyRow("root", 0, "Root duplicate"),
    )

    @Test
    fun copiesOnlySelectedBlocksInVisualOrderWithNestingAndInternalLines() {
        assertEquals(
            "Root\n    Grand\nOther",
            journalCopyText(rows, setOf("root", "grand", "other")),
        )
        assertEquals(
            "  Child\n  Second line\nOther",
            journalCopyText(rows, setOf("child", "other")),
        )
    }

    @Test
    fun neverAutoIncludesDescendantsOrDuplicatesAndAddsNoTrailingNewline() {
        val text = journalCopyText(rows, setOf("root"))
        assertEquals("Root", text)
        assertEquals("Root\nOther", journalCopyText(rows, setOf("root", "other")))
        assertEquals("", journalCopyText(rows, emptySet()))
    }

    @Test
    fun preservesSelectedLinesBeyondTheVisibleRowsOrder() {
        val deepOnly = listOf(
            JournalCopyRow("first", 0, "First"),
            JournalCopyRow("deep", 3, "Deep\nLine"),
        )
        assertEquals("      Deep\n      Line", journalCopyText(deepOnly, setOf("deep")))
        assertEquals("First", journalCopyText(deepOnly, setOf("first")))
    }
}
