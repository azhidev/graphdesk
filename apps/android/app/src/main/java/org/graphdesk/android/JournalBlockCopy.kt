package org.graphdesk.android

internal data class JournalCopyRow(val id: String, val depth: Int, val text: String)

/**
 * Formats explicitly selected outline rows in visual order as plain text.
 *
 * Nesting is represented with two leading spaces per depth, applied to every
 * line of a block so internal line breaks and relative indentation survive a
 * paste. Only selected, unique IDs are emitted; unselected descendants are
 * never included automatically. Rows are joined with a newline and no trailing
 * newline is added.
 */
internal fun journalCopyText(rows: List<JournalCopyRow>, selectedIds: Set<String>): String {
    if (selectedIds.isEmpty()) return ""
    val emitted = mutableSetOf<String>()
    val lines = mutableListOf<String>()
    for (row in rows) {
        if (row.id !in selectedIds || !emitted.add(row.id)) continue
        val prefix = "  ".repeat(row.depth.coerceAtLeast(0))
        lines += prefix + row.text.replace("\n", "\n$prefix")
    }
    return lines.joinToString("\n")
}
