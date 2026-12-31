package org.graphdesk.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class GraphSwitcherTest {
    @get:Rule val compose = createComposeRule()

    private val first = LocalGraph(GraphId("a"), "خانه")
    private val second = LocalGraph(GraphId("b"), "کار")
    private val third = LocalGraph(GraphId("c"), "یادداشت")
    private val graphs = listOf(first, second, third)

    @Test
    fun buttonTapOpensManagerAndTheUnifiedListMarksActiveAndOpensOtherGraph() {
        var browses = 0
        val opened = mutableListOf<GraphId>()
        val selection = QuickGraphSelection()
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column {
                        GraphSwitcherButton(first.displayName, true, true, selection,
                            onBrowse = { browses++ }, onChoose = { opened.add(it) })
                        GraphList(graphs, first.id, true, onOpen = { opened.add(it) })
                    }
                }
            }
        }
        compose.onAllNodesWithText(first.displayName).onFirst().performTouchInput { click() }
        compose.onNode(isSelected()).assert(hasText(first.displayName))
        compose.onNodeWithText(second.displayName).performClick()
        compose.runOnIdle {
            assertEquals(1, browses)
            assertEquals(listOf(second.id), opened)
        }
    }

    @Test
    fun originalFingerCanHighlightDifferentRowsAndSelectOnlyOnRelease() {
        val selection = QuickGraphSelection()
        val opened = mutableListOf<GraphId>()
        var browses = 0
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.fillMaxWidth()) {
                        GraphSwitcherButton(first.displayName, true, true, selection,
                            onBrowse = { browses++ }, onChoose = { opened.add(it) })
                        if (selection.pointer != null) {
                            QuickGraphPicker(graphs, first.id, true, selection,
                                Modifier.padding(top = 56.dp).heightIn(max = 200.dp))
                        }
                    }
                }
            }
        }
        val trigger = compose.onNode(hasClickAction() and hasText(first.displayName))
        fun hold() {
            trigger.performTouchInput { down(center) }
            compose.waitUntil(5_000) { selection.rows.containsKey(third.id) }
        }
        fun moveTo(id: GraphId) {
            val origin = trigger.fetchSemanticsNode().boundsInRoot.topLeft
            val point = compose.runOnIdle { selection.rows.getValue(id).center - origin }
            trigger.performTouchInput { moveTo(point) }
        }
        hold()
        moveTo(second.id)
        compose.runOnIdle {
            assertEquals(second.id, selection.highlight())
            assertEquals(emptyList<GraphId>(), opened)
        }
        moveTo(third.id)
        trigger.performTouchInput { up() }
        compose.runOnIdle {
            assertEquals(listOf(third.id), opened)
            assertNull(selection.pointer)
        }

        hold()
        trigger.performTouchInput { up() }
        hold()
        moveTo(second.id)
        trigger.performTouchInput { cancel() }
        compose.runOnIdle {
            assertEquals(listOf(third.id), opened)
            assertEquals(0, browses)
            assertNull(selection.pointer)
        }
    }
}
