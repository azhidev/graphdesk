package org.graphdesk.android

import org.graphdesk.ffi.JournalHistoryBatch
import org.graphdesk.ffi.WorkspaceOutline

/** Appends complete days so loading cannot resize placeholder rows above the reader. */
internal data class JournalHistory(
    val before: String,
    val outlines: List<WorkspaceOutline> = emptyList(),
    val hasMore: Boolean = true,
    val buffered: List<WorkspaceOutline>? = null,
    val requested: Boolean = false,
    val attempted: Boolean = false,
) {
    // One read-ahead batch stays outside the lazy list until the reader asks for history.
    val needsPrefetch get() = hasMore && buffered == null
    val canReveal get() = hasMore || buffered != null

    fun receive(cursor: String, batch: JournalHistoryBatch): JournalHistory {
        if (cursor != before || !needsPrefetch) return this
        val next = copy(buffered = batch.outlines.takeIf { it.isNotEmpty() }, hasMore = batch.hasMore)
        return if (requested) next.reveal() else next
    }

    fun reveal(): JournalHistory {
        val days = buffered ?: return copy(requested = hasMore, attempted = true)
        return copy(before = checkNotNull(days.last().page.journalDate), outlines = outlines + days,
            buffered = null, requested = false, attempted = true)
    }

    fun retreat() = if (requested) copy(requested = false) else this

    fun shouldLoad(scrollY: Float, userScroll: Boolean, itemsAfterViewport: Int): Boolean =
        (canReveal || !attempted) && scrollY < 0 && userScroll && itemsAfterViewport <= 4
}
