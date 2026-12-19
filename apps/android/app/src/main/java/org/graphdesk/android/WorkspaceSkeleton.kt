package org.graphdesk.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Static, space-reserving row group shown only while a destination's first load
 * is pending. It has no shimmer or looping animation; child shapes are hidden
 * from accessibility and the container announces the existing loading label.
 */
@Composable
internal fun WorkspaceSkeleton(
    modifier: Modifier = Modifier,
    rows: Int = 4,
    rowHeight: Dp = 56.dp,
    spacing: Dp = 6.dp,
) {
    val palette = LocalJournalColors.current
    val description = stringResource(R.string.workspace_loading)
    Column(
        modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = description
            liveRegion = LiveRegionMode.Polite
        },
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        repeat(rows.coerceAtLeast(0)) {
            Row(
                Modifier.fillMaxWidth()
                    .background(palette.headerTray, WorkspaceDesign.shape)
                    .heightIn(min = rowHeight)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(22.dp).background(palette.divider, RoundedCornerShape(6.dp)),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        Modifier.fillMaxWidth(0.62f).height(12.dp)
                            .background(palette.divider, RoundedCornerShape(4.dp)),
                    )
                    Box(
                        Modifier.fillMaxWidth(0.38f).height(10.dp)
                            .background(palette.divider, RoundedCornerShape(4.dp)),
                    )
                }
            }
        }
    }
}
