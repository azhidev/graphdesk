package org.graphdesk.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.graphdesk.ffi.JournalDropPlacement
import org.graphdesk.ffi.WorkspaceBlock

private const val previewRowLimit = 3

@Composable
internal fun JournalDragOverlay(
    roots: List<WorkspaceBlock>, pointer: () -> Offset?, drop: JournalTreeDrop?, list: LazyListState,
    rtl: Boolean, indentation: (Int) -> Dp, modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.clipToBounds()) {
        val viewportWidth = constraints.maxWidth
        val viewportHeight = constraints.maxHeight
        val previewWidth = (maxWidth * 0.54f).coerceAtMost(196.dp)
        if (drop != null) {
            val color = MaterialTheme.colorScheme.primary
            Canvas(Modifier.matchParentSize()) {
                val y = list.layoutInfo.dropLineY(drop).coerceIn(0f, size.height)
                val start = indentation(drop.depth).toPx().coerceAtMost(size.width / 2f)
                val end = 12.dp.toPx()
                val origin = Offset(if (rtl) size.width - start else start, y)
                drawLine(color, origin, Offset(if (rtl) end else size.width - end, y), 2.dp.toPx(), StrokeCap.Round)
                if (drop.placement == JournalDropPlacement.INSIDE) {
                    drawLine(color, origin - Offset(0f, 12.dp.toPx()), origin, 2.dp.toPx(), StrokeCap.Round)
                } else drawCircle(color, 4.dp.toPx(), origin)
            }
        }

        var previewHeight by remember { mutableIntStateOf(0) }
        Surface(
            // The pointer is measured from the physical left in both layout directions.
            Modifier.align(AbsoluteAlignment.TopLeft).width(previewWidth).absoluteOffset {
                val finger = pointer() ?: return@absoluteOffset IntOffset.Zero
                val gap = 14.dp.roundToPx()
                val width = previewWidth.roundToPx()
                val right = finger.x.roundToInt() + gap
                val left = if (right + width <= viewportWidth) right else finger.x.roundToInt() - gap - width
                val above = finger.y.roundToInt() - previewHeight - gap
                val below = finger.y.roundToInt() + gap
                val indicatorBelow = drop?.let { list.layoutInfo.dropLineY(it) >= finger.y } ?: false
                val top = if (indicatorBelow && above >= 0 || below + previewHeight > viewportHeight) above else below
                IntOffset(left.coerceIn(0, (viewportWidth - width).coerceAtLeast(0)),
                    top.coerceIn(0, (viewportHeight - previewHeight).coerceAtLeast(0)))
            }.onSizeChanged { previewHeight = it.height }.clearAndSetSemantics { testTag = "journal-drag-preview" },
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shadowElevation = 6.dp,
        ) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                for (root in roots.take(previewRowLimit)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(5.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                        Text(root.content.ifBlank { stringResource(R.string.journal_empty_block) }, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
                    }
                }
                if (roots.size > 1) {
                    Text(pluralStringResource(R.plurals.journal_drag_blocks, roots.size, roots.size),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }

        if (drop != null) {
            var labelHeight by remember { mutableIntStateOf(0) }
            Surface(
                Modifier.align(Alignment.TopEnd).padding(horizontal = 18.dp).absoluteOffset {
                    val gap = 3.dp.roundToPx()
                    val y = list.layoutInfo.dropLineY(drop).roundToInt()
                    val above = y - gap - labelHeight
                    val top = if (above >= 0) above else y + gap
                    IntOffset(0, top.coerceIn(0, (viewportHeight - labelHeight).coerceAtLeast(0)))
                }.onSizeChanged { labelHeight = it.height },
                shape = MaterialTheme.shapes.extraSmall, color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Text(stringResource(when (drop.placement) {
                    JournalDropPlacement.BEFORE -> R.string.journal_drop_before
                    JournalDropPlacement.AFTER_SUBTREE -> R.string.journal_drop_after
                    JournalDropPlacement.INSIDE -> R.string.journal_drop_inside
                }), Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

private fun LazyListLayoutInfo.dropLineY(drop: JournalTreeDrop): Float {
    val item = visibleItemsInfo.firstOrNull { it.key == drop.indicatorId }
    val y = if (item == null) viewportSize.height - 4 else {
        val edge = if (drop.placement == JournalDropPlacement.BEFORE) 0 else item.size
        item.offset - viewportStartOffset + edge
    }
    return y.coerceIn(0, (viewportSize.height - 1).coerceAtLeast(0)).toFloat()
}
