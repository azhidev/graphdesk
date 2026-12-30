package org.graphdesk.android

import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.graphdesk.ffi.WorkspaceBlock
import org.graphdesk.ffi.WorkspaceOutline
import org.graphdesk.ffi.WorkspacePage
import org.graphdesk.ffi.WorkspaceRelatedBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PagePathsTest {
    private fun page(id: String, title: String, journalDate: String? = null) =
        WorkspacePage(id, title, journalDate)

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
    fun pagePickerChoicesExcludeJournalDaysSearchTitlesAndSortOrdinaryPages() {
        val pages = listOf(
            page("journal-dey", "Dey 6, 1405 AP", "2026-12-27"),
            page("journal-iso", "2026-12-27", "2026-12-27"),
            page("beta", "Beta"),
            page("alpha", "Alpha"),
            page("child", "Alpha/Child"),
        )
        val all = pagePickerChoices(pages, "", WorkspaceCalendar.Gregorian, Locale.ENGLISH)
        assertEquals(listOf("alpha", "child", "beta"), all.map { it.id })
        assertEquals(listOf("alpha", "child"), pagePickerChoices(pages, " alp ", WorkspaceCalendar.Gregorian, Locale.ENGLISH).map { it.id })
        assertEquals(listOf("child"), pagePickerChoices(pages, "ALPHA/CH", WorkspaceCalendar.Gregorian, Locale.ENGLISH).map { it.id })
        assertTrue(pagePickerChoices(pages, "Dey 6", WorkspaceCalendar.Gregorian, Locale.ENGLISH).isEmpty())
        assertTrue(pagePickerChoices(pages, "2026-12-27", WorkspaceCalendar.Persian, Locale.ENGLISH).isEmpty())
    }

    @Test
    fun selectionLinkIssueGuardsBoundsLinksBracketsNewlinesAndSurrogates() {
        val linked = "a [[Old]] b"
        assertEquals(SelectionLinkIssue.Empty, selectionLinkIssue(linked, 3, 3))
        assertEquals(SelectionLinkIssue.OutOfBounds, selectionLinkIssue(linked, -1, 2))
        assertEquals(SelectionLinkIssue.OutOfBounds, selectionLinkIssue(linked, 3, 2))
        assertEquals(SelectionLinkIssue.OutOfBounds, selectionLinkIssue(linked, 0, linked.length + 1))
        assertEquals(SelectionLinkIssue.OverlapsLink, selectionLinkIssue(linked, 2, 5))
        assertEquals(SelectionLinkIssue.OverlapsLink, selectionLinkIssue(linked, 0, 9))
        assertEquals(SelectionLinkIssue.UnsafeBrackets, selectionLinkIssue(linked, 0, 2))
        assertEquals(SelectionLinkIssue.UnsafeBrackets, selectionLinkIssue(linked, 9, 11))
        assertEquals(SelectionLinkIssue.UnsafeBrackets, selectionLinkIssue("a [b] c", 0, 3))
        assertEquals(SelectionLinkIssue.UnsafeBrackets, selectionLinkIssue("x\ny", 0, 3))
        assertEquals(SelectionLinkIssue.InvalidTitle, selectionLinkIssue("   ", 0, 3))
        assertNull(selectionLinkIssue(linked, 0, 1))
        assertNull(selectionLinkIssue("\u0633\u0644\u0627\u0645 \u062f\u0646\u06cc\u0627", 5, 9))

        val emoji = "\uD83D\uDE00 word"
        assertEquals(SelectionLinkIssue.SplitSurrogate, selectionLinkIssue(emoji, 1, 3))
        assertEquals(SelectionLinkIssue.SplitSurrogate, selectionLinkIssue(emoji, 0, 1))
        assertNull(selectionLinkIssue(emoji, 3, 7))
    }

    @Test
    fun selectionLinkReplacementReplacesOnlyTheSafeRangeWithCanonicalToken() {
        assertEquals("a [[New]] b", selectionLinkReplacement("a old b", 2, 5, "  New  "))
        assertEquals(
            "\u0633\u0644\u0627\u0645 [[\u0635\u0641\u062d\u0647]]",
            selectionLinkReplacement("\u0633\u0644\u0627\u0645 \u062f\u0646\u06cc\u0627", 5, 9, "\u0635\u0641\u062d\u0647"),
        )
        assertEquals("\uD83D\uDE00 [[Page]]", selectionLinkReplacement("\uD83D\uDE00 word", 3, 7, "Page"))
        assertEquals("[[Page/Child]] tail", selectionLinkReplacement("head tail", 0, 4, " Page / Child "))
        assertNull(selectionLinkReplacement("a [[Old]] b", 0, 2, "New"))
        assertNull(selectionLinkReplacement("a old b", 2, 5, "Bad[Title"))
        assertNull(selectionLinkReplacement("a old b", 2, 5, "   "))
        assertNull(selectionLinkReplacement("a old b", -1, 2, "New"))
        assertNull(selectionLinkReplacement("a old b", 2, 2, "New"))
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

class RelatedBreadcrumbsTest {
    private fun outlineBlock(id: String, parent: String? = null, content: String = id) =
        WorkspaceBlock(id, parent, content, 0, emptyList(), null, null, null)

    private fun relatedBlock(id: String, parent: String? = null) =
        WorkspaceRelatedBlock(id, "link:$id", parent, false)

    private fun outline(page: WorkspacePage, vararg blocks: WorkspaceBlock) =
        WorkspaceOutline(page, blocks.toList(), false, false)

    @Test
    fun oneReadPerSourceProjectsStrictAncestorsInRootToParentOrder() = runBlocking {
        val roots = listOf(relatedBlock("link-b", "root"), relatedBlock("top"), relatedBlock("link-a", "parent"))
        for (page in listOf(WorkspacePage("note", "Note", null), WorkspacePage("day", "Day", "2026-12-26"))) {
            val reads = mutableListOf<String>()
            val result = relatedSourceBreadcrumbs(page.id, roots) { id ->
                reads += id
                GraphResult.Ok(outline(
                    page,
                    outlineBlock("link-a", "parent"),
                    outlineBlock("root", content = "\n  ریشه \r\n omitted detail"),
                    outlineBlock("parent", "root", content = " \t "),
                    outlineBlock("link-b", "root"),
                    outlineBlock("top"),
                    outlineBlock("unrelated", "parent"),
                ))
            }
            assertEquals(listOf(page.id), reads)
            val root = RelatedAncestor("root", "ریشه")
            assertEquals(listOf("link-b", "link-a"), result?.keys?.toList())
            assertEquals(listOf(root), result?.get("link-b"))
            assertEquals(listOf(root, RelatedAncestor("parent", "")), result?.get("link-a"))
        }
    }

    @Test
    fun topLevelOnlyDoesNotReadSourceAndFailureDoesNotReturnStaleCrumbs() = runBlocking {
        assertEquals(emptyMap<String, List<RelatedAncestor>>(), relatedSourceBreadcrumbs("page", listOf(relatedBlock("top"))) {
            error("A top-level block has no ancestors and needs no outline read")
        })
        val roots = listOf(relatedBlock("link", "parent"))
        assertNull(relatedSourceBreadcrumbs("page", roots) { GraphResult.Failed(GraphProblem.StaleSession) })
        assertNull(relatedSourceBreadcrumbs("page", roots) {
            GraphResult.Ok(outline(WorkspacePage("wrong-page", "Different", null),
                outlineBlock("link", "parent"), outlineBlock("parent")))
        })
    }

    @Test
    fun missingMovedOrCyclicSourceDoesNotExposePartialPath() = runBlocking {
        val roots = listOf(
            relatedBlock("missing", "valid-parent"),
            relatedBlock("moved", "old-parent"),
            relatedBlock("orphan", "orphan-parent"),
            relatedBlock("cyclic", "cycle-parent"),
            relatedBlock("valid", "valid-parent"),
        )
        val result = relatedSourceBreadcrumbs("page", roots) {
            GraphResult.Ok(outline(
                WorkspacePage("page", "Note", null),
                outlineBlock("moved", "valid-parent"),
                outlineBlock("orphan", "orphan-parent"),
                outlineBlock("orphan-parent", "absent"),
                outlineBlock("cyclic", "cycle-parent"),
                outlineBlock("cycle-parent", "cyclic"),
                outlineBlock("valid", "valid-parent"),
                outlineBlock("valid-parent"),
            ))
        }
        assertEquals(mapOf("valid" to listOf(RelatedAncestor("valid-parent", "valid-parent"))), result)
    }

    @Test
    fun duplicateAncestorTitlesKeepDistinctTargets() = runBlocking {
        val result = relatedSourceBreadcrumbs("page", listOf(relatedBlock("link", "child"))) {
            GraphResult.Ok(outline(
                WorkspacePage("page", "Note", null),
                outlineBlock("link", "child"),
                outlineBlock("child", "root", "Android\nSecond line"),
                outlineBlock("root", content = "Android"),
            ))
        }
        assertEquals(listOf(RelatedAncestor("root", "Android"), RelatedAncestor("child", "Android")), result?.get("link"))
    }
}
