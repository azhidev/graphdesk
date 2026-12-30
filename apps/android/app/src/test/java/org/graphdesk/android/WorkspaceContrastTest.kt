package org.graphdesk.android

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import org.graphdesk.ffi.WorkspaceLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceContrastTest {
    @Test fun mintTextKeepsRangesAndClickIdentityForSubpagesAndJournalDays() {
        val prefix = "سلام 🌱 "
        val page = "[[GraphDesk/Android]]"
        val day = "[[2026-12-26]]"
        val raw = prefix + page + " " + day + "!"
        val dayStart = prefix.length + page.length + 1
        val links = listOf(
            WorkspaceLink(prefix.length.toUInt(), (prefix.length + page.length).toUInt(), "page-id", null),
            WorkspaceLink(dayStart.toUInt(), (dayStart + day.length).toUInt(), "day-id", "2026-12-26"),
        )
        for (dark in listOf(false, true)) {
            val palette = journalColors(dark)
            val clicks = mutableListOf<String>()
            val shown = journalReadingLinks(raw, links, palette, done = false,
                dateLabel = { "Dey 5" }, onOpen = { clicks += it })
            assertEquals(prefix + "GraphDesk/Android Dey 5!", shown.text)
            val ranges = shown.getLinkAnnotations(0, shown.length)
            assertEquals(listOf("GraphDesk/Android", "Dey 5"), ranges.map { shown.text.substring(it.start, it.end) })
            for (range in ranges) {
                val link = range.item as LinkAnnotation.Clickable
                val style = checkNotNull(link.styles?.style)
                assertEquals(palette.accent, style.color)
                assertEquals(Color.Unspecified, style.background)
                assertEquals(FontWeight.Medium, style.fontWeight)
                assertEquals(TextDecoration.Underline, style.textDecoration)
                link.linkInteractionListener?.onClick(link)
            }
            assertEquals(listOf("page-id", "day-id"), clicks)
            val done = journalReadingLinks(raw, links, palette, done = true, dateLabel = { it }, onOpen = {})
            assertEquals(
                TextDecoration.Underline + TextDecoration.LineThrough,
                done.getLinkAnnotations(0, done.length).first().item.styles?.style?.textDecoration,
            )
            val a = palette.accent.luminance()
            for (paper in listOf(palette.pageBackground, palette.buttonActiveFill)) {
                val b = paper.luminance()
                assertTrue((maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f) >= 4.5f)
            }
        }
    }

    @Test
    fun readingActionsAndSecondaryLabelsHaveTextContrastOnBothThemes() {
        for (dark in listOf(false, true)) with(workspaceColors(dark)) {
            fun check(ink: Color, paper: Color) {
                val a = ink.luminance()
                val b = paper.luminance()
                val contrast = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
                assertTrue("Dark=$dark $ink on $paper has contrast $contrast", contrast >= 4.5f)
            }
            for (background in listOf(surface, surfaceContainer, surfaceContainerHigh, primaryContainer)) {
                check(onSurface, background)
                check(onSurfaceVariant, background)
                check(primary, background)
            }
            check(onPrimary, primary)
            check(onPrimaryContainer, primaryContainer)
            check(inversePrimary, inverseSurface)
            check(error, surface)
        }
    }
}
