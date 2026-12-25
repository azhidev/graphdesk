package org.graphdesk.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.launch
import org.graphdesk.ffi.WorkspaceBlock
import org.graphdesk.ffi.WorkspacePage

internal fun journalTitleKey(title: String): String =
    Normalizer.normalize(title.trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)

@Composable
internal fun JournalKeyboardTools(
    editor: JournalOutlineEditor,
    block: WorkspaceBlock,
    model: NoteViewModel,
    enabled: Boolean,
    canIndent: Boolean,
    canOutdent: Boolean,
    onIndent: (Boolean) -> Unit,
    moves: Map<JournalMove, JournalSiblingMove?>,
    onMove: (JournalSiblingMove) -> Unit,
    choosingPage: Boolean = false,
    onChoosingPageChange: (Boolean) -> Unit = {},
    selected: Boolean = false,
    selecting: Boolean = false,
    onToggleSelect: () -> Unit = {},
) {
    val session = editor.session
    val date = editor.date
    val id = block.id
    val scope = rememberCoroutineScope()
    val calendar = LocalWorkspaceCalendar.current
    val locale = LocalConfiguration.current.locales[0]
    val context = LocalContext.current.applicationContext
    val preferences = remember(context) { JournalToolbarPreferences(context) }
    var toolbar by remember(preferences) { mutableStateOf(preferences.read()) }
    val shortcuts = remember(toolbar) { toolbar.visible }
    var pageResult by remember(session, id) { mutableStateOf<GraphResult<List<WorkspacePage>>?>(null) }
    var retry by remember(session, id) { mutableLongStateOf(0) }
    var openingJournal by remember(session, id) { mutableStateOf(false) }
    var linkProblem by remember(session, id) { mutableStateOf<Int?>(null) }
    var creatingPage by remember(session, id) { mutableStateOf(false) }
    var createProblem by remember(session, id) { mutableStateOf<Int?>(null) }
    var query by remember(session, id, choosingPage) { mutableStateOf("") }
    val searchFocus = remember(session, id) { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun setChoosingPage(open: Boolean) {
        if (choosingPage == open) return
        linkProblem = null
        createProblem = null
        if (open) pageResult = null
        onChoosingPageChange(open)
    }

    fun insertPage(title: String, target: TextFieldValue?) {
        val inserted = title.isUsableJournalLink() && target != null &&
            editor.controller.insertAtSelection(session, id, "[[$title]]", target)
        if (inserted) {
            linkProblem = null
            setChoosingPage(false)
        } else {
            linkProblem = R.string.journal_link_retry
        }
    }

    fun linkJournal(shortcut: JournalShortcut) {
        if (openingJournal) return
        val targetDate = shortcut.dateFrom(LocalDate.now()) ?: return
        val target = editor.controller.insertionTarget(session, id)
        if (target == null) {
            linkProblem = R.string.journal_link_retry
            return
        }
        linkProblem = null
        openingJournal = true
        scope.launch {
            try {
                when (val result = model.ensureWorkspaceJournal(session, targetDate.toString())) {
                    is GraphResult.Ok -> insertPage(result.value.title, target)
                    is GraphResult.Failed -> linkProblem = R.string.journal_day_link_failed
                }
            } finally {
                openingJournal = false
            }
        }
    }

    fun createPage() {
        val title = query.trim()
        if (!enabled || creatingPage || !title.isUsableJournalLink()) return
        val existing = (pageResult as? GraphResult.Ok)?.value.orEmpty()
        if (existing.any { journalTitleKey(it.title) == journalTitleKey(title) }) return
        createProblem = null
        creatingPage = true
        scope.launch {
            try {
                when (val result = model.createWorkspacePage(session, title)) {
                    is GraphResult.Ok -> {
                        insertPage(result.value.title, editor.controller.insertionTarget(session, id))
                        pageResult = model.workspacePages(session)
                    }
                    is GraphResult.Failed -> createProblem = R.string.journal_page_create_failed
                }
            } finally {
                creatingPage = false
            }
        }
    }

    LaunchedEffect(session, id, choosingPage, retry) {
        if (choosingPage) pageResult = model.workspacePages(session)
    }
    LaunchedEffect(choosingPage) {
        if (choosingPage) {
            searchFocus.requestFocus()
            keyboard?.show()
        }
    }

    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    Box(
        Modifier.fillMaxWidth().testTag("journal-keyboard-tools").padding(
            horizontal = if (metrics.mobile) 9.dp else 14.dp,
            vertical = 6.dp,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 736.dp).fillMaxWidth(),
            shape = RoundedCornerShape(metrics.actionBarRadius),
            color = palette.actionBarBackground,
            contentColor = palette.bodyText,
            tonalElevation = 0.dp,
            shadowElevation = 4.dp,
            border = BorderStroke(1.dp, palette.actionBarBorder),
        ) {
            Column(Modifier.fillMaxWidth()) {
                if (choosingPage) {
                    val status = pageResult
                    val existingPages = (status as? GraphResult.Ok)?.value.orEmpty()
                    val queryText = query.trim()
                    val pages = remember(existingPages, queryText, calendar, locale) {
                        existingPages
                            .filter { page -> page.title.isUsableJournalLink() && page.matchesCalendarPage(queryText, calendar, locale) }
                            .sortedWith(compareByDescending<WorkspacePage> { it.journalDate }.thenBy { it.title })
                    }
                    val duplicate = queryText.isNotEmpty() &&
                        existingPages.any { journalTitleKey(it.title) == journalTitleKey(queryText) }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                            label = { Text(stringResource(R.string.journal_page_search)) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
                                .forUserContent(query),
                        )
                        when (status) {
                            null -> Text(
                                stringResource(R.string.workspace_loading),
                                Modifier.padding(horizontal = 2.dp, vertical = 6.dp),
                                style = journalBlockTextStyle(),
                            )
                            is GraphResult.Failed -> TextButton(onClick = { retry++ }) {
                                Text(stringResource(R.string.retry_open))
                            }
                            is GraphResult.Ok -> {
                                if (pages.isNotEmpty()) {
                                    LazyColumn(Modifier.heightIn(max = 144.dp).fillMaxWidth()) {
                                        items(pages, key = { it.id }) { page ->
                                            val title = remember(page, calendar, locale) { page.calendarTitle(calendar, locale) }
                                            Text(
                                                title,
                                                Modifier.fillMaxWidth().clickable(enabled = enabled && !openingJournal && !creatingPage) {
                                                    insertPage(page.title, editor.controller.insertionTarget(session, id))
                                                }
                                                    .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 12.dp),
                                                style = journalBlockTextStyle().forUserContent(title),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                } else if (queryText.isEmpty()) {
                                    Text(
                                        stringResource(R.string.workspace_no_pages),
                                        Modifier.padding(horizontal = 2.dp, vertical = 6.dp),
                                        style = journalBlockTextStyle(),
                                    )
                                }
                                if (queryText.isNotEmpty() && !duplicate && queryText.isUsableJournalLink()) {
                                    Text(
                                        stringResource(R.string.journal_page_create, queryText),
                                        Modifier.fillMaxWidth()
                                            .clickable(enabled = enabled && !openingJournal && !creatingPage) { createPage() }
                                            .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 12.dp),
                                        style = journalBlockTextStyle().forUserContent(queryText),
                                        color = palette.accent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        createProblem?.let { problem ->
                            Text(
                                stringResource(problem),
                                Modifier.padding(horizontal = 2.dp, vertical = 4.dp)
                                    .semantics { liveRegion = LiveRegionMode.Polite },
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                linkProblem?.let { problem ->
                    Text(
                        stringResource(problem),
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(metrics.actionBarPadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val canUseTools = enabled && !openingJournal && !creatingPage
                    SlidingToolRow(
                        modifier = Modifier.weight(1f),
                        spacing = if (metrics.mobile) 0.dp else 3.dp,
                    ) {
                        for (shortcut in shortcuts) when (shortcut) {
                            JournalShortcut.Indent, JournalShortcut.Outdent -> {
                                val indent = shortcut == JournalShortcut.Indent
                                val allowed = if (indent) canIndent else canOutdent
                                JournalToolButton(
                                    onClick = { onIndent(indent) },
                                    icon = if (indent) R.drawable.journal_indent else R.drawable.journal_outdent,
                                    contentDescription = stringResource(shortcut.label),
                                    enabled = canUseTools && allowed && !selecting,
                                    height = 44.dp,
                                    minWidth = metrics.actionButtonMinWidth,
                                    horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                                    color = palette.toolsText,
                                )
                            }
                            JournalShortcut.MoveUp, JournalShortcut.MoveDown,
                            JournalShortcut.MoveFirst, JournalShortcut.MoveBottom -> {
                                val move = shortcut.move?.let(moves::get)
                                val icon = when (shortcut) {
                                    JournalShortcut.MoveUp -> R.drawable.journal_up
                                    JournalShortcut.MoveDown -> R.drawable.journal_down
                                    JournalShortcut.MoveFirst -> R.drawable.journal_first
                                    else -> R.drawable.journal_last
                                }
                                JournalToolButton(
                                    onClick = { move?.let(onMove) },
                                    icon = icon,
                                    contentDescription = stringResource(shortcut.label),
                                    enabled = canUseTools && move != null && !selecting,
                                    height = 44.dp,
                                    minWidth = metrics.actionButtonMinWidth,
                                    horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                                    color = palette.toolsText,
                                )
                            }
                            JournalShortcut.Todo -> {
                                val isTodo = block.taskStatus == "todo"
                                JournalToolButton(
                                    onClick = { editor.controller.toggleTodo(session, date, block) },
                                    icon = if (isTodo) R.drawable.journal_ok else R.drawable.journal_task,
                                    contentDescription = stringResource(
                                        if (isTodo) R.string.journal_task_clear_todo else R.string.journal_task_mark_todo,
                                    ),
                                    enabled = canUseTools && !selecting,
                                    active = isTodo,
                                    activeFill = palette.toolsActiveFill,
                                    height = 44.dp,
                                    minWidth = metrics.actionButtonMinWidth,
                                    horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                                    color = palette.toolsText,
                                )
                            }
                            JournalShortcut.Page -> JournalToolButton(
                                onClick = { setChoosingPage(!choosingPage) },
                                icon = R.drawable.workspace_pages,
                                label = stringResource(if (choosingPage) R.string.cancel else shortcut.label),
                                enabled = canUseTools && !selecting,
                                active = choosingPage,
                                outline = true,
                                activeFill = palette.toolsActiveFill,
                                height = 44.dp,
                                minWidth = metrics.actionButtonMinWidth,
                                horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                                color = palette.toolsText,
                            )
                            JournalShortcut.Today, JournalShortcut.Yesterday, JournalShortcut.Tomorrow -> {
                                JournalToolButton(
                                    onClick = { linkJournal(shortcut) },
                                    icon = shortcut.icon,
                                    label = stringResource(shortcut.label),
                                    enabled = canUseTools && !selecting,
                                    height = 44.dp,
                                    minWidth = metrics.actionButtonMinWidth,
                                    horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                                    color = palette.toolsText,
                                )
                            }
                            JournalShortcut.SelectBlocks -> JournalToolButton(
                                onClick = {
                                    if (choosingPage) setChoosingPage(false)
                                    onToggleSelect()
                                },
                                icon = R.drawable.journal_select_blocks,
                                label = stringResource(shortcut.label),
                                enabled = canUseTools,
                                active = selected,
                                activeFill = palette.toolsActiveFill,
                                height = 44.dp,
                                minWidth = metrics.actionButtonMinWidth,
                                horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                                color = palette.toolsText,
                            )
                        }
                    }
                    Box(
                        Modifier.padding(horizontal = 4.dp).width(1.dp).height(24.dp)
                            .background(palette.divider),
                    )
                    JournalToolbarCustomizationButton(toolbar) { changed ->
                        if (changed != toolbar) {
                            toolbar = changed
                            preferences.save(changed)
                            if (JournalShortcut.Page in changed.hidden) setChoosingPage(false)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Horizontally sliding command row. Overflow chevrons only appear when content extends past an
 * edge, so touch swipes, taps and the configured shortcut order are never intercepted.
 */
@Composable
private fun SlidingToolRow(
    modifier: Modifier = Modifier,
    spacing: androidx.compose.ui.unit.Dp = 0.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val state = rememberScrollState()
    val scope = rememberCoroutineScope()
    val canBack by remember(state) { derivedStateOf { state.value > 0 } }
    val canForward by remember(state) { derivedStateOf { state.value < state.maxValue } }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val distance = with(LocalDensity.current) { 140.dp.toPx() }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (canBack) {
            IconButton(
                onClick = { scope.launch { state.animateScrollBy(-distance) } },
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    painterResource(R.drawable.journal_down),
                    stringResource(R.string.journal_toolbar_scroll_back),
                    Modifier.size(16.dp).rotate(if (rtl) -90f else 90f),
                )
            }
        }
        Row(
            Modifier.weight(1f).horizontalScroll(state),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
        if (canForward) {
            IconButton(
                onClick = { scope.launch { state.animateScrollBy(distance) } },
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    painterResource(R.drawable.journal_down),
                    stringResource(R.string.journal_toolbar_scroll_forward),
                    Modifier.size(16.dp).rotate(if (rtl) 90f else -90f),
                )
            }
        }
    }
}

private fun String.isUsableJournalLink(): Boolean = isNotBlank() && none { it in "[]\r\n" }
