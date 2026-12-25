package org.graphdesk.android

import java.time.LocalDate
import org.graphdesk.android.JournalShortcut.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalToolbarSettingsTest {
    @Test
    fun hiddenShortcutsKeepTheirPositionThroughSaveAndRestore() {
        val ordered = JournalToolbarSettings().drop(Tomorrow, Today, after = false)
        val hidden = ordered.order.fold(ordered) { settings, shortcut -> settings.setVisible(shortcut, false) }
        val reopened = JournalToolbarSettings.restore(hidden.savedOrder(), hidden.savedHidden())
        assertTrue(reopened.visible.isEmpty())
        assertEquals(ordered.order, reopened.order)
        assertEquals(listOf(Tomorrow, Today), reopened.setVisible(Today, true).setVisible(Tomorrow, true).visible)
    }

    @Test
    fun dragAndArrowMovesUseTheFullOrderIncludingHiddenShortcuts() {
        val original = JournalToolbarSettings().setVisible(Outdent, false)
        val dropped = original.drop(Indent, Outdent, after = true)
        assertEquals(listOf(Outdent, Indent, MoveUp), dropped.order.take(3))
        val movedUp = dropped.moveTo(MoveUp, 1)
        assertEquals(listOf(Outdent, MoveUp, Indent), movedUp.order.take(3))
        assertEquals(listOf(MoveUp, Indent), movedUp.visible.take(2))
        assertEquals(movedUp, movedUp.drop(MoveUp, MoveUp, after = true))
        assertEquals(movedUp, movedUp.moveTo(Indent, -1))
        assertEquals(movedUp, JournalToolbarSettings.restore(movedUp.savedOrder(), movedUp.savedHidden()))
    }

    @Test
    fun previousSettingsKeepTheirKnownOrderAndOfferNewShortcuts() {
        val restored = JournalToolbarSettings.restore("Page,Obsolete,Page,Today", "Page,Obsolete")
        assertEquals(listOf(Page, Today), restored.order.take(2))
        assertEquals(JournalShortcut.entries.size, restored.order.size)
        assertEquals(SelectBlocks, restored.visible.last())
        assertEquals(setOf(Page), restored.hidden)
    }

    @Test
    fun selectBlocksIsAvailableAtTheEndOfTheDefaultOrder() {
        assertEquals(SelectBlocks, JournalToolbarSettings().order.last())
        assertEquals(SelectBlocks, JournalToolbarSettings().visible.last())
    }

    @Test
    fun everyShortcutHasAnActionIcon() {
        val icons = JournalShortcut.entries.map { it.icon }
        assertTrue(icons.all { it != 0 })
        assertEquals(JournalShortcut.entries.size, icons.toSet().size)
    }

    @Test
    fun dateShortcutsCrossGregorianAndJalaliCivilBoundaries() {
        for ((last, first) in listOf(
            "2024-02-29" to "2024-03-01",
            "2026-12-31" to "2027-01-01",
            "2024-04-19" to "2024-04-20", // Farvardin 31 to Ordibehesht 1
            "2025-03-20" to "2025-03-21", // Esfand 30 to Farvardin 1
        )) {
            val before = LocalDate.parse(last)
            val after = LocalDate.parse(first)
            assertEquals(after, Tomorrow.dateFrom(before))
            assertEquals(before, Today.dateFrom(before))
            assertEquals(before, Yesterday.dateFrom(after))
        }
    }
}
