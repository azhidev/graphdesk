package org.graphdesk.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import java.time.LocalDate
import kotlinx.coroutines.launch
import org.graphdesk.ffi.WorkspaceBlock
import org.graphdesk.ffi.WorkspacePage

private enum class PagePanelMode { Closed, LinkContext, Picker }

private data class PageLinkTarget(
    val start: Int,
    val end: Int,
    val token: String,
    val label: String,
)

private data class SelectionLinkSnapshot(
    val start: Int,
    val end: Int,
    val selectedText: String,
    val blockText: String,
)

private sealed interface PendingLinkChoice {
    val title: String
    data class Existing(override val title: String) : PendingLinkChoice
    data class Create(override val title: String) : PendingLinkChoice
}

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
    var panelMode by remember(session, id) { mutableStateOf(PagePanelMode.Closed) }
    var linkTarget by remember(session, id) { mutableStateOf<PageLinkTarget?>(null) }
    var selectionTarget by remember(session, id) { mutableStateOf<SelectionLinkSnapshot?>(null) }
    var cursorTarget by remember(session, id) { mutableStateOf<TextFieldValue?>(null) }
    var pendingChoice by remember(session, id) { mutableStateOf<PendingLinkChoice?>(null) }
    var applying by remember(session, id) { mutableStateOf(false) }
    var panelGeneration by remember(session, id) { mutableIntStateOf(0) }
    var pageResult by remember(session, id) { mutableStateOf<GraphResult<List<WorkspacePage>>?>(null) }
    var retry by remember(session, id) { mutableLongStateOf(0) }
    var openingJournal by remember(session, id) { mutableStateOf(false) }
    var linkProblem by remember(session, id) { mutableStateOf<Int?>(null) }
    var creatingPage by remember(session, id) { mutableStateOf(false) }
    var createProblem by remember(session, id) { mutableStateOf<Int?>(null) }
    var query by remember(session, id) { mutableStateOf("") }
    val searchFocus = remember(session, id) { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun closePanel() {
        val wasOpen = panelMode != PagePanelMode.Closed || choosingPage
        panelGeneration++
        panelMode = PagePanelMode.Closed
        linkTarget = null
        selectionTarget = null
        cursorTarget = null
        pendingChoice = null
        applying = false
        linkProblem = null
        createProblem = null
        query = ""
        if (wasOpen) onChoosingPageChange(false)
    }

    fun insertPage(title: String, target: TextFieldValue?) {
        val inserted = title.isUsableJournalLink() && target != null &&
            editor.controller.insertAtSelection(session, id, "[[$title]]", target)
        if (inserted) {
            linkProblem = null
            closePanel()
        } else {
            linkProblem = R.string.journal_link_retry
        }
    }

    fun openForCursor() {
        panelGeneration++
        val target = editor.controller.insertionTarget(session, id)
        linkProblem = null
        createProblem = null
        pageResult = null
        pendingChoice = null
        applying = false
        if (target != null && target.selection.min != target.selection.max) {
            val start = target.selection.min
            val end = target.selection.max
            val issue = selectionLinkIssue(target.text, start, end)
            if (target.composition != null || issue != null) {
                linkTarget = null
                selectionTarget = null
                cursorTarget = null
                panelMode = PagePanelMode.Closed
                query = ""
                linkProblem = if (target.composition != null) {
                    R.string.journal_link_retry
                } else {
                    R.string.journal_link_selection_unsafe
                }
                if (choosingPage) onChoosingPageChange(false)
                return
            }
            linkTarget = null
            selectionTarget = SelectionLinkSnapshot(start, end, target.text.substring(start, end), target.text)
            cursorTarget = null
            query = checkNotNull(selectionTarget).selectedText
            panelMode = PagePanelMode.Picker
        } else {
            val inline = target?.let { inlineLinkAt(it.text, it.selection.start) }
            if (inline != null && target != null) {
                selectionTarget = null
                cursorTarget = null
                linkTarget = PageLinkTarget(
                    start = inline.start,
                    end = inline.end,
                    token = target.text.substring(inline.start, inline.end),
                    label = inline.label,
                )
                query = ""
                panelMode = PagePanelMode.LinkContext
            } else {
                linkTarget = null
                selectionTarget = null
                cursorTarget = target
                query = ""
                panelMode = PagePanelMode.Picker
            }
        }
        if (!choosingPage) onChoosingPageChange(true)
    }

    fun startChangePage() {
        if (linkTarget == null) {
            closePanel()
            return
        }
        pageResult = null
        linkProblem = null
        createProblem = null
        pendingChoice = null
        selectionTarget = null
        cursorTarget = null
        query = ""
        panelMode = PagePanelMode.Picker
    }

    fun applyTitle(
        title: String,
        existing: PageLinkTarget?,
        snapshot: SelectionLinkSnapshot?,
        savedCursor: TextFieldValue?,
    ) {
        if (applying) return
        if (!title.isUsableJournalLink()) {
            linkProblem = R.string.journal_page_invalid_title
            return
        }
        applying = true
        val replacedOrInserted = when {
            existing != null -> {
                val target = editor.controller.insertionTarget(session, id)
                target != null && editor.controller.replaceRange(
                    session, id, existing.start, existing.end, existing.token, "[[$title]]",
                )
            }
            snapshot != null -> editor.controller.replaceRange(
                session, id, snapshot.start, snapshot.end, snapshot.selectedText, "[[$title]]",
                expectedBlock = snapshot.blockText,
            )
            else -> savedCursor != null &&
                editor.controller.insertAtSelection(session, id, "[[$title]]", savedCursor)
        }
        if (replacedOrInserted) {
            linkProblem = null
            closePanel()
        } else {
            applying = false
            linkProblem = R.string.journal_link_retry
        }
    }

    fun chooseExisting(title: String) {
        if (!enabled || creatingPage || applying) return
        val snapshot = selectionTarget
        if (snapshot != null && snapshot.selectedText != title) {
            pendingChoice = PendingLinkChoice.Existing(title)
            linkProblem = null
            return
        }
        applyTitle(title, linkTarget, selectionTarget, cursorTarget)
    }

    fun removeLink() {
        val existing = linkTarget
        if (existing == null) {
            closePanel()
            return
        }
        val target = editor.controller.insertionTarget(session, id)
        val removed = target != null && editor.controller.replaceRange(
            session, id, existing.start, existing.end, existing.token, existing.label,
        )
        if (removed) {
            linkProblem = null
            closePanel()
        } else {
            linkProblem = R.string.journal_link_retry
        }
    }

    fun targetStillMatches(): Boolean {
        val current = editor.controller.insertionTarget(session, id) ?: return false
        if (current.composition != null) return false
        val snapshot = selectionTarget
        if (snapshot != null) return current.text == snapshot.blockText
        val saved = cursorTarget
        if (saved != null) return current.text == saved.text && current.selection == saved.selection
        val existing = linkTarget ?: return false
        if (existing.start < 0 || existing.end > current.text.length || existing.start >= existing.end) {
            return false
        }
        return current.text.substring(existing.start, existing.end) == existing.token
    }

    fun performCreatePage(title: String) {
        if (!enabled || creatingPage) return
        if (!title.isUsableJournalLink()) {
            createProblem = R.string.journal_page_invalid_title
            return
        }
        val existing = (pageResult as? GraphResult.Ok)?.value.orEmpty()
        if (pageTitleConflicts(existing.map { it.title }, title)) {
            createProblem = R.string.journal_page_duplicate_title
            return
        }
        if (!targetStillMatches()) {
            linkProblem = R.string.journal_link_retry
            return
        }
        createProblem = null
        creatingPage = true
        val generation = panelGeneration
        val existingLink = linkTarget
        val snapshot = selectionTarget
        val savedCursor = cursorTarget
        scope.launch {
            try {
                if (model.parseJournalDateLabel(title) != null) {
                    if (panelGeneration == generation) createProblem = R.string.journal_page_date_label
                    return@launch
                }
                if (panelGeneration != generation) return@launch
                when (val result = model.createWorkspacePage(session, title)) {
                    is GraphResult.Ok -> {
                        if (panelGeneration == generation) {
                            applyTitle(result.value.title, existingLink, snapshot, savedCursor)
                            if (panelMode == PagePanelMode.Picker && panelGeneration == generation) {
                                pageResult = model.workspacePages(session)
                            }
                        }
                    }
                    is GraphResult.Failed -> if (panelGeneration == generation) {
                        createProblem = when (result.problem) {
                            GraphProblem.Invalid -> R.string.journal_page_invalid_title
                            GraphProblem.Conflict -> R.string.journal_page_duplicate_title
                            else -> R.string.journal_page_create_failed
                        }
                    }
                }
            } finally {
                creatingPage = false
            }
        }
    }

    fun requestCreate(title: String) {
        if (!enabled || creatingPage || applying) return
        val snapshot = selectionTarget
        if (snapshot != null && snapshot.selectedText != title) {
            pendingChoice = PendingLinkChoice.Create(title)
            linkProblem = null
            return
        }
        performCreatePage(title)
    }

    fun confirmPending() {
        val choice = pendingChoice ?: return
        pendingChoice = null
        when (choice) {
            is PendingLinkChoice.Existing -> applyTitle(choice.title, linkTarget, selectionTarget, cursorTarget)
            is PendingLinkChoice.Create -> performCreatePage(choice.title)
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

    // The parent owns whether the panel suppresses block blur; mirror an
    // external close (for example after focusing another block) locally.
    LaunchedEffect(choosingPage) {
        if (!choosingPage && panelMode != PagePanelMode.Closed) {
            panelGeneration++
            panelMode = PagePanelMode.Closed
            linkTarget = null
            selectionTarget = null
            cursorTarget = null
            pendingChoice = null
            applying = false
            query = ""
            linkProblem = null
            createProblem = null
        }
    }
    LaunchedEffect(session, id, panelMode, retry) {
        if (panelMode == PagePanelMode.Picker) pageResult = model.workspacePages(session)
    }
    LaunchedEffect(panelMode) {
        if (panelMode == PagePanelMode.Picker) {
            repeat(4) { attempt ->
                try {
                    searchFocus.requestFocus()
                    keyboard?.show()
                    return@LaunchedEffect
                } catch (_: IllegalStateException) {
                    if (attempt < 3) withFrameNanos { }
                }
            }
        }
    }

    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val panelOpen = panelMode != PagePanelMode.Closed || choosingPage
    val canUseTools = enabled && !openingJournal && !creatingPage
    Box(
        Modifier.fillMaxWidth().testTag("journal-keyboard-tools").padding(
            horizontal = if (metrics.mobile) 9.dp else 14.dp,
            vertical = 2.dp,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 736.dp).fillMaxWidth(),
            shape = RoundedCornerShape(metrics.actionBarRadius),
            color = palette.actionBarBackground,
            contentColor = palette.bodyText,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = BorderStroke(1.dp, palette.actionBarBorder),
        ) {
            Column(Modifier.fillMaxWidth()) {
                if (panelMode == PagePanelMode.Picker) {
                    val status = pageResult
                    val existingPages = (status as? GraphResult.Ok)?.value.orEmpty()
                    val queryText = query.trim()
                    val canonicalQuery = remember(queryText) { canonicalPageTitle(queryText) }
                    val pages = remember(existingPages, queryText, calendar, locale) {
                        pagePickerChoices(existingPages, queryText, calendar, locale)
                    }
                    var dateLabelProblem by remember(session, id, canonicalQuery) { mutableStateOf<String?>(null) }
                    LaunchedEffect(session, id, canonicalQuery) {
                        dateLabelProblem = canonicalQuery?.let { model.parseJournalDateLabel(it) }
                    }
                    val duplicate = canonicalQuery != null &&
                        pageTitleConflicts(existingPages.map { it.title }, canonicalQuery)
                    val validationProblem = when {
                        queryText.isEmpty() -> null
                        canonicalQuery == null -> R.string.journal_page_invalid_title
                        dateLabelProblem != null -> R.string.journal_page_date_label
                        duplicate -> R.string.journal_page_duplicate_title
                        else -> null
                    }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = {
                                query = it
                                pendingChoice = null
                                createProblem = null
                                linkProblem = null
                            },
                            modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                            label = { Text(stringResource(R.string.journal_page_search)) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
                                .forUserContent(query),
                        )
                        val pending = pendingChoice
                        val snapshot = selectionTarget
                        if (pending != null && snapshot != null) {
                            val previewTitle = pending.title
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    stringResource(R.string.journal_link_replace_preview, snapshot.selectedText, "[[$previewTitle]]"),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                selectionLinkReplacement(snapshot.blockText, snapshot.start, snapshot.end, previewTitle)?.let { preview ->
                                    Text(
                                        preview,
                                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                        style = journalBlockTextStyle().forUserContent(preview),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { confirmPending() }, enabled = canUseTools) {
                                        Text(stringResource(R.string.journal_link_replace_confirm))
                                    }
                                    TextButton(onClick = { pendingChoice = null }) {
                                        Text(stringResource(R.string.cancel))
                                    }
                                }
                            }
                        }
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
                                                Modifier.fillMaxWidth().clickable(enabled = canUseTools) {
                                                    chooseExisting(page.title)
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
                                if (queryText.isNotEmpty() && canonicalQuery != null && !duplicate &&
                                    dateLabelProblem == null && validationProblem == null
                                ) {
                                    Text(
                                        stringResource(R.string.journal_page_create, canonicalQuery),
                                        Modifier.fillMaxWidth()
                                            .clickable(enabled = canUseTools) { requestCreate(canonicalQuery) }
                                            .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 12.dp),
                                        style = journalBlockTextStyle().forUserContent(canonicalQuery),
                                        color = palette.accent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        (createProblem ?: validationProblem)?.let { problem ->
                            Text(
                                stringResource(problem),
                                Modifier.padding(horizontal = 2.dp, vertical = 4.dp)
                                    .semantics { liveRegion = LiveRegionMode.Polite },
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                } else if (panelMode == PagePanelMode.LinkContext) {
                    linkTarget?.let { target ->
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                "[[${target.label}]]",
                                Modifier.padding(horizontal = 2.dp),
                                style = journalBlockTextStyle().forUserContent(target.label),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                TextButton(
                                    onClick = { startChangePage() },
                                    enabled = canUseTools,
                                ) {
                                    Text(stringResource(R.string.journal_link_change_page))
                                }
                                TextButton(
                                    onClick = { removeLink() },
                                    enabled = canUseTools,
                                ) {
                                    Text(stringResource(R.string.journal_link_remove))
                                }
                            }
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
                    Modifier.fillMaxWidth().padding(horizontal = metrics.actionBarPadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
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
                                    height = 48.dp,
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
                                    height = 48.dp,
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
                                    height = 48.dp,
                                    minWidth = metrics.actionButtonMinWidth,
                                    horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                                    color = palette.toolsText,
                                )
                            }
                            JournalShortcut.Page -> JournalToolButton(
                                onClick = {
                                    if (panelMode != PagePanelMode.Closed || choosingPage) closePanel()
                                    else openForCursor()
                                },
                                icon = R.drawable.workspace_pages,
                                label = stringResource(if (panelOpen) R.string.cancel else shortcut.label),
                                enabled = canUseTools && !selecting,
                                active = panelOpen,
                                outline = true,
                                activeFill = palette.toolsActiveFill,
                                height = 48.dp,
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
                                    height = 48.dp,
                                    minWidth = metrics.actionButtonMinWidth,
                                    horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                                    color = palette.toolsText,
                                )
                            }
                            JournalShortcut.SelectBlocks -> JournalToolButton(
                                onClick = {
                                    if (panelMode != PagePanelMode.Closed || choosingPage) closePanel()
                                    onToggleSelect()
                                },
                                icon = R.drawable.journal_select_blocks,
                                label = stringResource(shortcut.label),
                                enabled = canUseTools,
                                active = selected,
                                activeFill = palette.toolsActiveFill,
                                height = 48.dp,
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
                            if (JournalShortcut.Page in changed.hidden) closePanel()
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
    // Keep the offset while editing, but start at the configured leading shortcut
    // when an editor is reopened rather than restoring an old hidden viewport.
    val state = remember { ScrollState(0) }
    val scope = rememberCoroutineScope()
    val canBack by remember(state) { derivedStateOf { state.value > 0 } }
    val canForward by remember(state) { derivedStateOf { state.value < state.maxValue } }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val distance = with(LocalDensity.current) { 140.dp.toPx() }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (canBack) {
            IconButton(
                onClick = { scope.launch { state.animateScrollBy(-distance) } },
                modifier = Modifier.size(48.dp),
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
                modifier = Modifier.size(48.dp),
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
