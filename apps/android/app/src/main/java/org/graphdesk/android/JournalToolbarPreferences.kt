package org.graphdesk.android

import android.content.Context
import java.time.LocalDate

internal enum class JournalShortcut(
    val label: Int, val icon: Int, private val dayOffset: Long? = null, val move: JournalMove? = null,
) {
    // Page is first so it is visible on typical phone widths without scrolling.
    Page(R.string.journal_link_page, R.drawable.workspace_pages),
    Indent(R.string.journal_indent, R.drawable.journal_indent),
    Outdent(R.string.journal_outdent, R.drawable.journal_outdent),
    MoveUp(R.string.journal_move_up, R.drawable.journal_up, move = JournalMove.Up),
    MoveDown(R.string.journal_move_down, R.drawable.journal_down, move = JournalMove.Down),
    MoveFirst(R.string.journal_move_first, R.drawable.journal_first, move = JournalMove.First),
    MoveBottom(R.string.journal_move_bottom, R.drawable.journal_last, move = JournalMove.Bottom),
    Todo(R.string.journal_task_todo, R.drawable.journal_task),
    Today(R.string.journal_today, R.drawable.journal_today, 0),
    Yesterday(R.string.journal_yesterday, R.drawable.journal_yesterday, -1),
    Tomorrow(R.string.journal_tomorrow, R.drawable.journal_tomorrow, 1),
    SelectBlocks(R.string.journal_select_blocks, R.drawable.journal_select_blocks);

    fun dateFrom(today: LocalDate): LocalDate? = dayOffset?.let(today::plusDays)
}

internal data class JournalToolbarSettings(
    val order: List<JournalShortcut> = JournalShortcut.entries,
    val hidden: Set<JournalShortcut> = emptySet(),
) {
    val visible get() = order.filterNot(hidden::contains)

    fun setVisible(shortcut: JournalShortcut, visible: Boolean) =
        copy(hidden = if (visible) hidden - shortcut else hidden + shortcut)

    fun moveTo(shortcut: JournalShortcut, position: Int): JournalToolbarSettings {
        if (shortcut !in order || position !in order.indices || order[position] == shortcut) return this
        return copy(order = order.toMutableList().apply { remove(shortcut); add(position, shortcut) })
    }

    fun drop(shortcut: JournalShortcut, target: JournalShortcut, after: Boolean): JournalToolbarSettings {
        if (shortcut == target || target !in order) return this
        val remaining = order - shortcut
        val position = remaining.indexOf(target) + if (after) 1 else 0
        return moveTo(shortcut, position)
    }

    fun savedOrder() = order.joinToString(",") { it.name }
    fun savedHidden() = order.filter(hidden::contains).joinToString(",") { it.name }

    companion object {
        /** Bumped when the default order changes; explicit custom orders stay untouched. */
        const val CURRENT_VERSION = 2
        private val LEGACY_DEFAULT_ORDER = listOf(
            JournalShortcut.Indent, JournalShortcut.Outdent, JournalShortcut.MoveUp, JournalShortcut.MoveDown, JournalShortcut.MoveFirst, JournalShortcut.MoveBottom,
            JournalShortcut.Todo, JournalShortcut.Page, JournalShortcut.Today, JournalShortcut.Yesterday, JournalShortcut.Tomorrow, JournalShortcut.SelectBlocks,
        )

        fun restore(
            order: String?,
            hidden: String?,
            version: Int = CURRENT_VERSION,
        ): JournalToolbarSettings {
            fun parse(value: String?) = value.orEmpty().split(',').mapNotNull { name ->
                JournalShortcut.entries.firstOrNull { it.name == name }
            }.distinct()
            val hiddenSet = parse(hidden).toSet()
            if (order.isNullOrBlank()) return JournalToolbarSettings(hidden = hiddenSet)
            val known = parse(order)
            val ordered = if (version < CURRENT_VERSION && known == LEGACY_DEFAULT_ORDER) {
                // Migrate only the untouched legacy default; hidden state is preserved.
                JournalShortcut.entries
            } else {
                known + JournalShortcut.entries.filterNot(known::contains)
            }
            return JournalToolbarSettings(ordered, hiddenSet)
        }
    }
}

internal class JournalToolbarPreferences(context: Context) {
    private val store = context.getSharedPreferences("journal_toolbar", Context.MODE_PRIVATE)

    fun read() = JournalToolbarSettings.restore(
        store.getString("order", null),
        store.getString("hidden", null),
        store.getInt("version", 1),
    )

    fun save(value: JournalToolbarSettings) {
        store.edit()
            .putString("order", value.savedOrder())
            .putString("hidden", value.savedHidden())
            .putInt("version", JournalToolbarSettings.CURRENT_VERSION)
            .apply()
    }
}
