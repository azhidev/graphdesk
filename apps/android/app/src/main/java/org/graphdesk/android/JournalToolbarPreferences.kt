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
        private const val PAGE_FIRST_VERSION = 3
        const val CURRENT_VERSION = PAGE_FIRST_VERSION

        fun restore(
            order: String?,
            hidden: String?,
            version: Int = CURRENT_VERSION,
        ): JournalToolbarSettings {
            fun parse(value: String?) = value.orEmpty().split(',').mapNotNull { name ->
                JournalShortcut.entries.firstOrNull { it.name == name }
            }.distinct()
            val known = parse(order)
            val settings = JournalToolbarSettings(
                known + JournalShortcut.entries.filterNot(known::contains), parse(hidden).toSet(),
            )
            return if (version < PAGE_FIRST_VERSION) {
                // Surface Page once without disturbing the other shortcuts.
                settings.moveTo(JournalShortcut.Page, 0).setVisible(JournalShortcut.Page, true)
            } else {
                settings
            }
        }
    }
}

internal class JournalToolbarPreferences(context: Context) {
    private val store = context.getSharedPreferences("journal_toolbar", Context.MODE_PRIVATE)

    fun read(): JournalToolbarSettings {
        val version = store.getInt("version", 1)
        val settings = JournalToolbarSettings.restore(
            store.getString("order", null), store.getString("hidden", null), version,
        )
        // Save the migrated order, visibility and marker in the same preference edit.
        if (version < JournalToolbarSettings.CURRENT_VERSION) save(settings)
        return settings
    }

    fun save(value: JournalToolbarSettings) {
        store.edit()
            .putString("order", value.savedOrder())
            .putString("hidden", value.savedHidden())
            .putInt("version", JournalToolbarSettings.CURRENT_VERSION)
            .apply()
    }
}
