package org.graphdesk.android

import org.graphdesk.ffi.JournalDropPlacement
import org.graphdesk.ffi.WorkspaceBlock

internal enum class JournalMove(val label: Int, val icon: Int) {
    Up(R.string.journal_move_up, R.drawable.journal_up),
    Down(R.string.journal_move_down, R.drawable.journal_down),
    First(R.string.journal_move_first, R.drawable.journal_first),
    Bottom(R.string.journal_move_bottom, R.drawable.journal_last),
}

internal data class JournalSiblingMove(val ids: List<String>, val before: String?)

internal class JournalSiblingOrder(blocks: List<WorkspaceBlock>, selected: Set<String>) {
    private val matching = blocks.filter { it.id in selected }
    private val parent = matching.firstOrNull()?.parentId
    private val siblings = blocks.filter { it.parentId == parent }.map { it.id }
    private val group = siblings.filter(selected::contains)
    private val remaining = siblings.filterNot(selected::contains)
    private val valid = group.isNotEmpty() && group.size == selected.size

    fun move(direction: JournalMove): JournalSiblingMove? {
        if (!valid) return null
        val first = siblings.indexOf(group.first())
        val last = siblings.indexOf(group.last())
        val before = when (direction) {
            JournalMove.Up -> siblings.getOrNull(first - 1) ?: return null
            JournalMove.Down -> {
                if (last == siblings.lastIndex) return null
                siblings.getOrNull(last + 2)
            }
            JournalMove.First -> remaining.firstOrNull()
            JournalMove.Bottom -> null
        }
        return insertBefore(before)
    }

    private fun insertBefore(before: String?): JournalSiblingMove? {
        if (!valid) return null
        val index = before?.let(remaining::indexOf) ?: remaining.size
        val next = remaining.take(index) + group + remaining.drop(index)
        return JournalSiblingMove(group, before).takeIf { next != siblings }
    }
}

internal data class JournalTreeDrop(
    val targetId: String,
    val placement: JournalDropPlacement,
    val indicatorId: String,
    val depth: Int,
)

internal fun journalDropPlacement(rowFraction: Float): JournalDropPlacement = when {
    rowFraction < 0.28f -> JournalDropPlacement.BEFORE
    rowFraction >= 0.72f -> JournalDropPlacement.AFTER_SUBTREE
    else -> JournalDropPlacement.INSIDE
}

/** Index the visible outline once per drag. Folded subtrees still move in storage. */
internal class JournalDragPlan(private val visible: List<WorkspaceBlock>, selected: Set<String>) {
    private val indices = visible.withIndex().associate { it.value.id to it.index }
    private val depth = IntArray(visible.size)
    private val lastDescendant = IntArray(visible.size) { visible.lastIndex }
    private val blocked = BooleanArray(visible.size)
    val roots: List<WorkspaceBlock>
    val rootIds: List<String>

    init {
        val open = ArrayDeque<Int>()
        for ((index, block) in visible.withIndex()) {
            depth[index] = block.parentId?.let(indices::get)?.let { depth[it] + 1 } ?: 0
            while (open.isNotEmpty() && depth[open.last()] >= depth[index]) {
                lastDescendant[open.removeLast()] = index - 1
            }
            open.addLast(index)
        }
        roots = buildList {
            var covered = -1
            for ((index, block) in visible.withIndex()) {
                if (index <= covered || block.id !in selected) continue
                add(block)
                covered = lastDescendant[index]
                blocked.fill(true, index, covered + 1)
            }
        }
        rootIds = roots.map { it.id }
    }

    fun drop(target: String, placement: JournalDropPlacement): JournalTreeDrop? {
        val index = indices[target] ?: return null
        if (roots.isEmpty() || blocked[index]) return null
        val indicator = if (placement == JournalDropPlacement.BEFORE) index else lastDescendant[index]
        val indentation = depth[index] + if (placement == JournalDropPlacement.INSIDE) 1 else 0
        return JournalTreeDrop(target, placement, visible[indicator].id, indentation)
    }
}
