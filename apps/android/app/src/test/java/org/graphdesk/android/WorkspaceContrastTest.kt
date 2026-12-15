package org.graphdesk.android

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceContrastTest {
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
