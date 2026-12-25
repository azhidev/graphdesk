package org.graphdesk.android

import org.graphdesk.ffi.WorkspacePage
import org.graphdesk.ffi.WorkspaceRelatedBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PagePathsTest {
    private fun page(id: String, title: String) = WorkspacePage(id, title, null)

    private fun block(id: String, parentId: String? = null, hasChildren: Boolean = false) =
        WorkspaceRelatedBlock(id, "text:$id", parentId, hasChildren)

    @Test
    fun canonicalPageTitleTrimsSegmentsKeepsCaseAndRejectsUnsafeTitles() {
        assertEquals("graphdesk", canonicalPageTitle("  graphdesk  "))
        assertEquals("graphdesk/Android", canonicalPageTitle(" graphdesk / Android "))
        assertEquals("\u00e9cole/Year 1", canonicalPageTitle("e\u0301cole / Year 1"))
        for (invalid in listOf("", "   ", "a//b", "/a", "a/", "a / ", "a[b", "a]b", "a/b[c", "a\rb", "a\nb")) {
            assertNull("expected invalid: $invalid", canonicalPageTitle(invalid))
        }
    }

    @Test
    fun normalizedPathKeyNormalizesUnicodeCaseAndEverySegment() {
        assertEquals(listOf("graphdesk", "android"), normalizedPathSegments("  GraphDesk / Android "))
        assertEquals("graphdesk/android", pagePathKey("GraphDesk/Android"))
        assertEquals(pagePathKey("GraphDesk/\u00c9cole"), pagePathKey("graphdesk/e\u0301cole"))
        assertEquals("\u00e9cole", pagePathKey("  E\u0301cole  "))
    }

    @Test
    fun pageTitleConflictsDetectStoredKeyAndNormalizedPathCollisions() {
        assertTrue(pageTitleConflicts(listOf("Graph Desk"), "  graph desk  "))
        assertTrue(pageTitleConflicts(listOf("GraphDesk/Android"), "graphdesk / android"))
        assertTrue(pageTitleConflicts(listOf("GraphDesk / Android"), "GraphDesk/Android"))
        assertTrue(pageTitleConflicts(listOf("\u00d1otes"), "n\u0303otes"))
        assertFalse(pageTitleConflicts(listOf("Graph Desk"), "Graph/Desk"))
        assertFalse(pageTitleConflicts(listOf("GraphDesk/Android"), "GraphDesk/Android/Habits"))
        assertFalse(pageTitleConflicts(listOf("GraphDesk/Android"), "GraphDesk/Desktop"))
        assertFalse(pageTitleConflicts(listOf("GraphDesk"), "GraphDesk/Android"))
        assertFalse(pageTitleConflicts(listOf("GraphDesk"), "   "))
        assertFalse(pageTitleConflicts(emptyList(), "GraphDesk"))
    }

    @Test
    fun journalLinkLabelsRejectUnsafeInputAndNormalizeDisplayText() {
        assertTrue("Page".isUsableJournalLink())
        assertTrue(" A/B ".isUsableJournalLink())
        assertFalse("   ".isUsableJournalLink())
        assertFalse("".isUsableJournalLink())
        assertFalse("A[B".isUsableJournalLink())
        assertFalse("A]B".isUsableJournalLink())
        assertFalse("A\rB".isUsableJournalLink())
        assertFalse("A\nB".isUsableJournalLink())
        assertEquals("Page / Child", inlineLinkLabel("[[  Page / Child  ]]"))
        assertEquals("\u00e9cole", inlineLinkLabel("[[e\u0301cole]]"))
    }

    @Test
    fun inlinePageLinksMirrorCoreParsingWithUtf16Spans() {
        val text = "\uD83D\uDE00 [[\u0633\u0644\u0627\u0645]] \u0648 [[Page/Child]]!"
        assertEquals(29, text.length)
        val links = inlinePageLinks(text)
        assertEquals(
            listOf(
                InlinePageLink(3, 11, "\u0633\u0644\u0627\u0645", journalTitleKey("\u0633\u0644\u0627\u0645")),
                InlinePageLink(14, 28, "Page/Child", "page/child"),
            ),
            links,
        )
        assertEquals(listOf("page/child"), inlinePageLinks("[[Page/Child]]").map { it.key })
        assertEquals(listOf("A", "B"), inlinePageLinks("[[A]][[B]]").map { it.label })
        assertTrue(inlinePageLinks("no links here").isEmpty())
    }

    @Test
    fun inlinePageLinksSkipInvalidTokensAfterConsumingClosingBrackets() {
        val spaced = inlinePageLinks("[[ ]] [[ok]]")
        assertEquals(listOf(InlinePageLink(6, 12, "ok", "ok")), spaced)
        val bracketed = inlinePageLinks("[[a[b]] [[ok]]")
        assertEquals(listOf(InlinePageLink(8, 14, "ok", "ok")), bracketed)
        val multiline = inlinePageLinks("[[a\nb]] [[ok]]")
        assertEquals(listOf(InlinePageLink(8, 14, "ok", "ok")), multiline)
        val unclosedFirst = inlinePageLinks("[[unclosed [[ok]]")
        assertTrue(unclosedFirst.isEmpty())
        assertTrue(inlinePageLinks("[[]]").isEmpty())
        assertEquals(listOf("A"), inlinePageLinks("[[A]] [[B").map { it.label })
    }

    @Test
    fun inlineLinkAtRequiresStrictInteriorCursorPositions() {
        val text = "a [[Page]] b"
        val link = InlinePageLink(2, 10, "Page", "page")
        for (cursor in listOf(0, 1, 2, 10, 11, 12)) {
            assertNull("cursor $cursor", inlineLinkAt(text, cursor))
        }
        for (cursor in 3..9) {
            assertEquals("cursor $cursor", link, inlineLinkAt(text, cursor))
        }
        assertNull(inlineLinkAt(text, -1))

        val adjacent = "[[A]][[B]]"
        assertNull(inlineLinkAt(adjacent, 0))
        assertEquals("A", inlineLinkAt(adjacent, 4)?.label)
        assertNull(inlineLinkAt(adjacent, 5))
        assertEquals("B", inlineLinkAt(adjacent, 6)?.label)
        assertEquals("B", inlineLinkAt(adjacent, 9)?.label)
        assertNull(inlineLinkAt(adjacent, 10))
    }

    @Test
    fun buildPageTreeRowsBuildsCollapsibleHierarchyWithFullPathLabels() {
        val pages = listOf(
            page("p1", "graphdesk"),
            page("p2", "graphdesk/android"),
            page("p3", "graphdesk/android/Habits"),
            page("p4", "graphdesk/desktop"),
            page("p5", "standalone"),
        )
        val rows = buildPageTreeRows(pages, emptySet())
        assertEquals(listOf("p1", "p2", "p3", "p4", "p5"), rows.map { it.page?.id })
        assertEquals(
            listOf(
                "graphdesk",
                "graphdesk/android",
                "graphdesk/android/Habits",
                "graphdesk/desktop",
                "standalone",
            ),
            rows.map { it.label },
        )
        assertEquals(
            listOf("graphdesk", "graphdesk/android", "graphdesk/android/habits", "graphdesk/desktop", "standalone"),
            rows.map { it.pathKey },
        )
        assertEquals(listOf(0, 1, 2, 1, 0), rows.map { it.depth })
        assertEquals(listOf(true, true, false, false, false), rows.map { it.hasChildren })
        assertTrue(rows.none { it.synthetic })
        assertEquals(rows.size, rows.map { it.key }.distinct().size)

        val rootCollapsed = buildPageTreeRows(pages, setOf("graphdesk"))
        assertEquals(listOf("p1", "p5"), rootCollapsed.map { it.page?.id })
        val childCollapsed = buildPageTreeRows(pages, setOf("graphdesk/android"))
        assertEquals(listOf("p1", "p2", "p4", "p5"), childCollapsed.map { it.page?.id })
        assertEquals(listOf("p1", "p2", "p3", "p4", "p5"), buildPageTreeRows(pages, setOf("standalone")).map { it.page?.id })
    }

    @Test
    fun buildPageTreeRowsSynthesizesMissingAncestorsAndKeepsSameNamesDistinct() {
        val rows = buildPageTreeRows(
            listOf(page("c1", "Alpha/Shared"), page("c2", "Beta/Shared")),
            emptySet(),
        )
        assertEquals(listOf("group:alpha", "page:c1", "group:beta", "page:c2"), rows.map { it.key })
        assertEquals(listOf(null, "c1", null, "c2"), rows.map { it.page?.id })
        assertEquals(listOf(true, false, true, false), rows.map { it.synthetic })
        assertEquals(listOf("Alpha", "Alpha/Shared", "Beta", "Beta/Shared"), rows.map { it.label })
        assertEquals(listOf("alpha", "alpha/shared", "beta", "beta/shared"), rows.map { it.pathKey })
        assertEquals(listOf(0, 1, 0, 1), rows.map { it.depth })
        assertEquals(listOf(true, false, true, false), rows.map { it.hasChildren })

        val collapsed = buildPageTreeRows(
            listOf(page("c1", "Alpha/Shared"), page("c2", "Beta/Shared")),
            setOf("alpha"),
        )
        assertEquals(listOf("group:alpha", "group:beta", "page:c2"), collapsed.map { it.key })

        val deep = buildPageTreeRows(listOf(page("deep", "Work/Projects/Alpha")), emptySet())
        assertEquals(listOf("group:work", "group:work/projects", "page:deep"), deep.map { it.key })
        assertEquals(listOf("Work", "Work/Projects", "Work/Projects/Alpha"), deep.map { it.label })
        assertEquals(listOf(0, 1, 2), deep.map { it.depth })
        assertEquals(listOf(null, null, "deep"), deep.map { it.page?.id })
        assertEquals(listOf(true, true, false), deep.map { it.hasChildren })
        assertEquals(listOf(true, true, false), deep.map { it.synthetic })
    }

    @Test
    fun buildPageTreeRowsRetainsDuplicateNormalizedPathsInOneNode() {
        val pages = listOf(page("d1", "Notes/Sub"), page("d2", "notes/sub"), page("d3", "notes/sub/leaf"))
        val rows = buildPageTreeRows(pages, emptySet())
        assertEquals(listOf("group:notes", "page:d1", "page:d2", "page:d3"), rows.map { it.key })
        assertEquals(listOf(0, 1, 1, 2), rows.map { it.depth })
        assertEquals(listOf("Notes/Sub", "notes/sub", "notes/sub/leaf"), rows.drop(1).map { it.label })
        assertEquals(listOf(true, false, false), rows.drop(1).map { it.hasChildren })
        assertEquals(listOf("group:notes"), buildPageTreeRows(pages, setOf("notes")).map { it.key })
        assertEquals(
            listOf("group:notes", "page:d1", "page:d2"),
            buildPageTreeRows(pages, setOf("notes/sub")).map { it.key },
        )
    }

    @Test
    fun relatedRootBlocksPrunesDirectDescendantsAndKeepsIndirectOverlaps() {
        val direct = listOf(
            block("a", null, hasChildren = true),
            block("b", "a", hasChildren = true),
            block("c", "b"),
            block("d"),
        )
        assertEquals(listOf("a", "d"), relatedRootBlocks(direct).map { it.id })
        assertEquals(
            listOf("a"),
            relatedRootBlocks(listOf(block("a", null, true), block("a", "x"))).map { it.id },
        )

        // The unlinked intermediate hides the ancestry from the direct payload.
        val overlap = listOf(block("a", null, true), block("grand", "middle", true))
        assertEquals(listOf("a", "grand"), relatedRootBlocks(overlap).map { it.id })
    }

    @Test
    fun relatedDescendantRowsKeepOrderDepthAndSkipOtherRootSubtrees() {
        val descendants = listOf(
            block("x", "root", true),
            block("y", "x"),
            block("z", "root", true),
            block("w", "z"),
        )
        val rows = relatedDescendantRows("root", descendants)
        assertEquals(
            listOf("x" to 1, "y" to 2, "z" to 1, "w" to 2),
            rows.map { it.block.id to it.depth },
        )
        assertEquals(1, relatedDescendantRows("root", listOf(block("x", "root"), block("x", "root"))).size)

        // Overlap: grand is a visible root of its own, so expanding a skips grand
        // and its subtree; grand's own expansion still lists its child.
        val overlap = listOf(
            block("middle", "root", true),
            block("grand", "middle", true),
            block("great", "grand"),
            block("sibling", "root"),
        )
        val underRoot = relatedDescendantRows("root", overlap, otherRoots = setOf("root", "grand"))
        assertEquals(listOf("middle" to 1, "sibling" to 1), underRoot.map { it.block.id to it.depth })
        val underGrand = relatedDescendantRows("grand", listOf(block("great", "grand")), otherRoots = setOf("root", "grand"))
        assertEquals(listOf("great" to 1), underGrand.map { it.block.id to it.depth })
    }
}
