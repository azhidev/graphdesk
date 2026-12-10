package org.graphdesk.android

import org.graphdesk.ffi.JournalHistoryBatch
import org.graphdesk.ffi.WorkspaceOutline

/** Appends complete days so loading cannot resize placeholder rows above the reader. */
internal data class JournalHistory(
    val before: String,
    val outlines: List<WorkspaceOutline> = emptyList(),
    val hasMore: Boolean = true,
) {
    fun append(batch: JournalHistoryBatch): JournalHistory = copy(
        before = batch.outlines.lastOrNull()?.page?.journalDate ?: before,
        outlines = outlines + batch.outlines,
        hasMore = batch.hasMore,
    )

    fun shouldLoad(scrollY: Float, userScroll: Boolean, itemsAfterViewport: Int): Boolean =
        hasMore && scrollY < 0 && userScroll && itemsAfterViewport <= 4
}
