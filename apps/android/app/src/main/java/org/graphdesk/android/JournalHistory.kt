package org.graphdesk.android

import org.graphdesk.ffi.WorkspacePage

/** Only page metadata is indexed. Block outlines are read as each window is displayed. */
internal class JournalHistory(anchor: String, pages: List<WorkspacePage>) {
    private val dates = pages.mapNotNull { it.journalDate }.filter { it < anchor }.distinct().sortedDescending()

    data class Window(val dates: List<String>, val hasMore: Boolean)

    fun window(limit: Int): Window = Window(dates.take(limit), limit < dates.size)
}
