package org.graphdesk.android

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.graphdesk.ffi.JournalBlockAction
import org.graphdesk.ffi.JournalStructureResult
import org.graphdesk.ffi.WorkspaceBlock
import org.graphdesk.ffi.WorkspaceOutline
import org.graphdesk.ffi.WorkspacePage
import java.time.LocalDate

@Composable
internal fun JournalScreen(
    editor: NoteEditor,
    model: NoteViewModel,
    onOpenPage: (String) -> Unit,
) {
    var today by remember { mutableStateOf(LocalDate.now()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                today = LocalDate.now()
                delay(30_000)
            }
        }
    }
    val session = editor.key.sessionId
    val recoveredDraftRevision by remember(model, session) {
        model.journal.state.map { it?.takeIf { state -> state.session == session }?.let { state -> state.revision } }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(null)
    var selectedDate by rememberSaveable(session.value) { mutableStateOf<String?>(null) }
    var chooseDate by rememberSaveable(session.value) { mutableStateOf(false) }
    val date = selectedDate?.let(LocalDate::parse) ?: today
    val locale = LocalConfiguration.current.locales[0]
    val calendar = LocalWorkspaceCalendar.current
    val focusManager = LocalFocusManager.current
    var compact by rememberSaveable(session.value) { mutableStateOf(false) }
    val history = remember(session, today) { JournalHistory() }
    val feedList = key(session, today) { rememberLazyListState() }
    var scrollToToday by remember(session) { mutableLongStateOf(0) }
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val keyboardOpen by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val showingToday = selectedDate == null

    LaunchedEffect(feedList, showingToday, scrollToToday) {
        if (showingToday && scrollToToday > 0) {
            feedList.scrollToItem(0)
            scrollToToday = 0
        }
    }

    fun leaveDay() {
        focusManager.clearFocus()
        model.journalEdits.leaveLine(session, date.toString())
        model.journalEdits.exit(session)
    }

    var lastPastDay by remember(session) { mutableStateOf<LocalDate?>(null) }
    fun openDay(day: LocalDate) {
        leaveDay()
        if (day < today) lastPastDay = day
        selectedDate = day.takeUnless { it == today }?.toString()
    }

    BackHandler(enabled = !showingToday) { openDay(today) }
    var retry by remember { mutableLongStateOf(0L) }
    val todayResult = remember(session, today) { mutableStateOf<GraphResult<WorkspaceOutline?>?>(null) }
    val pickedResult = remember(session, date) { mutableStateOf<GraphResult<WorkspaceOutline?>?>(null) }
    var result by if (showingToday) todayResult else pickedResult
    val currentDayLoaded = result is GraphResult.Ok
    val refresh by remember(model, session) { model.journalEdits.refreshes(session) }.collectAsStateWithLifecycle(null)
    LaunchedEffect(session, date, refresh?.structure) {
        refresh?.structure?.outline?.takeIf { it.page.journalDate == date.toString() && result is GraphResult.Ok }?.let {
            result = GraphResult.Ok(it)
            if (!showingToday) history.refresh(date, it)
        }
    }
    LaunchedEffect(session, date, recoveredDraftRevision, refresh?.revision, retry) {
        val loaded = model.workspaceJournal(session, date.toString())
        if (loaded is GraphResult.Ok || result !is GraphResult.Ok) result = loaded
        if (!showingToday && loaded is GraphResult.Ok) history.refresh(date, loaded.value)
    }

    LaunchedEffect(history, showingToday, currentDayLoaded, history.request) {
        if (showingToday && currentDayLoaded) {
            history.prefetch(today, { model.workspacePages(session) }) { day ->
                model.workspaceJournal(session, day.toString())
            }
        }
    }
    LaunchedEffect(history, showingToday, lastPastDay, refresh?.revision, recoveredDraftRevision) {
        val day = lastPastDay
        if (showingToday && day != null) {
            val loaded = model.workspaceJournal(session, day.toString())
            if (loaded is GraphResult.Ok) history.refresh(day, loaded.value)
        }
    }

    val outline = (result as? GraphResult.Ok)?.value
    val blockEditor = if (refresh?.ready == true && result is GraphResult.Ok)
        JournalOutlineEditor(model.journalEdits, session, date.toString(), outline?.page?.id) else null
    Column(Modifier.fillMaxSize()) {
        if (!keyboardOpen) JournalFeedControls(
            compact = compact,
            onChooseToday = {
                scrollToToday++
                openDay(today)
            },
            onChooseDay = {
                leaveDay()
                chooseDate = true
            },
            onLayout = { compact = it },
        )
        Box(Modifier.weight(1f)) {
            key(date) {
                OutlineView(
                    outline?.blocks.orEmpty(), onOpenPage, blockEditor, refresh?.structure, model,
                    header = {
                        JournalEditRecovery(session, model.journalEdits, onOpenPage)
                        JournalDraftRecovery(editor, model, locale, calendar)
                        if (result !is GraphResult.Ok) WorkspaceLoadStatus(result, onRetry = { retry++ })
                    },
                    journalCompact = compact,
                    list = if (showingToday) feedList else rememberLazyListState(),
                    pinnedHeader = { JournalDateHeading(date, today, compact, calendar, locale) },
                    history = history.takeIf { showingToday && currentDayLoaded },
                    historyItems = {
                        if (showingToday) {
                            for (day in history.visible) {
                                journalHistoryItems(day, today, compact, calendar, locale, onOpenDay = { openDay(it) })
                            }
                        }
                    },
                )
            }
        }
    }
    if (chooseDate) JournalDayPicker(date, today, onSelect = { chosen ->
        openDay(chosen)
        chooseDate = false
    }, onDismiss = { chooseDate = false })
}

@Composable
private fun JournalDraftRecovery(editor: NoteEditor, model: NoteViewModel, locale: java.util.Locale, calendar: WorkspaceCalendar) {
    val session = editor.key.sessionId
    val state by model.journal.state.collectAsStateWithLifecycle()
    val journal = state?.takeIf { it.session == session }
    val draft = journal?.draft
    if (draft == null && journal?.loadedDrafts.isNullOrEmpty() && journal?.recoveryProblem == null) return
    var expanded by rememberSaveable(session) { mutableStateOf(false) }
    Text(
        stringResource(R.string.journal_drafts),
        modifier = Modifier.clickable { expanded = !expanded }.padding(vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
    )
    if (!expanded) return
    var confirmDiscard by remember { mutableStateOf(false) }
    if (confirmDiscard && draft != null && journal.work == null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.journal_discard_title)) },
            text = { Text(stringResource(
                if (draft.sealedForRetry) R.string.journal_discard_detail else R.string.journal_discard_draft_detail,
            )) },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.cancel)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    model.journal.discard(session)
                    confirmDiscard = false
                }) { Text(stringResource(R.string.time_discard)) }
            },
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (draft == null) {
            for (pending in journal?.loadedDrafts.orEmpty()) {
                val label = remember(pending.date, locale, calendar) { calendar.formatDay(LocalDate.parse(pending.date), locale) }
                Column {
                    Text(
                        pending.content, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    )
                    TextButton(
                        enabled = journal?.work == null,
                        onClick = { model.journal.resume(session, pending.id) },
                    ) {
                        Text(stringResource(
                            if (pending.conflict) R.string.journal_review_draft else R.string.journal_resume_draft, label,
                        ))
                    }
                }
            }
        }
        if (draft != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                JournalTextBox(
                    value = draft.value,
                    onValueChange = { model.journal.edit(session, draft.date, it) },
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.journal_capture),
                    placeholder = true,
                    enabled = journal.ready && journal.work != JournalSession.Work.Loading,
                    readOnly = draft.sealedForRetry || journal?.work == JournalSession.Work.Discarding,
                    onNext = { if (draft.canAdd) model.addJournalBlock(editor.key) },
                )
                TextButton(
                    onClick = { model.addJournalBlock(editor.key) },
                    enabled = journal.work == null && draft.canAdd,
                ) {
                    Text(stringResource(if (draft.sealedForRetry) R.string.retry_save else R.string.save))
                }
            }
        }
        val status = when {
            journal?.work == JournalSession.Work.Adding -> R.string.saving
            draft?.problem == GraphProblem.Conflict -> R.string.journal_recovery_conflict
            draft?.problem != null -> R.string.journal_save_failed
            journal?.recoveryProblem != null -> R.string.journal_recovery_failed
            draft?.saved != null -> R.string.journal_draft_saved
            else -> null
        }
        if (status != null) {
            Text(
                stringResource(status),
                color = if (draft?.problem != null || journal?.recoveryProblem != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = if (draft?.problem != null || journal?.recoveryProblem != null)
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
            )
        }
        if (draft != null) {
            if (journal?.recoveryProblem != null && draft.needsCapture) {
                TextButton(onClick = { model.journal.capture(session) }) { Text(stringResource(R.string.recovery_retry)) }
            }
            TextButton(onClick = { confirmDiscard = true }, enabled = journal.work == null) {
                Text(stringResource(R.string.time_discard))
            }
        } else if (journal?.work == null && journal?.recoveryProblem != null) {
            TextButton(onClick = { model.journal.load(session) }) { Text(stringResource(R.string.recovery_retry)) }
        }
    }
}

@Composable
internal fun WorkspacePagesScreen(
    session: SessionId,
    model: NoteViewModel,
    onOpenPage: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var retry by remember { mutableLongStateOf(0L) }
    var result by remember(session) { mutableStateOf<GraphResult<List<WorkspacePage>>?>(null) }
    LaunchedEffect(session, retry) { result = model.workspacePages(session) }
    val locale = LocalConfiguration.current.locales[0]
    val calendar = LocalWorkspaceCalendar.current
    val pages = remember(query, result, calendar, locale) {
        (result as? GraphResult.Ok)?.value.orEmpty().filter { it.matchesCalendarPage(query, calendar, locale) }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item("heading") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                WorkspaceHeading(stringResource(R.string.workspace_pages))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.workspace_search_pages)) },
                    singleLine = true,
                )
                when (val loaded = result) {
                    is GraphResult.Ok -> if (pages.isEmpty()) Text(stringResource(R.string.workspace_no_pages))
                    else -> WorkspaceLoadStatus(loaded, onRetry = { retry++ })
                }
            }
        }
        items(pages, key = { it.id }) { page ->
            TextButton(onClick = { onOpenPage(page.id) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Text(page.calendarTitle(calendar, locale), style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
                }
            }
        }
    }
}

@Composable
internal fun WorkspacePageScreen(
    session: SessionId,
    page: String,
    model: NoteViewModel,
    onOpenPage: (String) -> Unit,
    onBack: () -> Unit,
) {
    var retry by remember { mutableLongStateOf(0L) }
    var result by remember(session, page) { mutableStateOf<GraphResult<WorkspaceOutline>?>(null) }
    val refresh by remember(model, session) { model.journalEdits.refreshes(session) }.collectAsStateWithLifecycle(null)
    LaunchedEffect(session, page, refresh?.structure) {
        refresh?.structure?.outline?.takeIf { it.page.id == page && result is GraphResult.Ok }?.let {
            result = GraphResult.Ok(it)
        }
    }
    LaunchedEffect(session, page, refresh?.revision, retry) {
        val loaded = model.workspacePage(session, page)
        if (loaded is GraphResult.Ok || result !is GraphResult.Ok) result = loaded
    }
    val outline = (result as? GraphResult.Ok)?.value
    val blockEditor = outline?.page?.journalDate?.takeIf { refresh?.ready == true }?.let { date ->
        JournalOutlineEditor(model.journalEdits, session, date, page)
    }
    OutlineView(outline?.blocks.orEmpty(), onOpenPage, blockEditor, refresh?.structure, model, header = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.workspace_back)) }
            if (outline != null) {
                WorkspaceHeading(outline.page.calendarTitle(LocalWorkspaceCalendar.current, LocalConfiguration.current.locales[0]))
                if (outline.blocks.isEmpty() && blockEditor == null) Text(stringResource(R.string.workspace_empty_page))
            } else WorkspaceLoadStatus(result, onRetry = { retry++ })
        }
    })
}

private val journalMargin = 12.dp
private val journalHandleWidth = 32.dp
private val journalContentGap = 5.dp
private val journalDisclosureWidth = 32.dp
private val journalRowInset = 4.dp
private val journalIndentStep = 14.dp
private const val maxVisibleIndent = 5

internal data class OutlineRow(
    val block: WorkspaceBlock, val depth: Int, val hasChildren: Boolean, val canMoveUp: Boolean, val canMoveDown: Boolean,
) {
    val gutterLevels get() = depth.coerceAtMost(maxVisibleIndent)
}

private data class JournalRangeDrag(val anchor: String, val y: Float)

private data class JournalIndentPreview(
    val roots: Set<String>,
    val originalParent: String?,
    val increase: Boolean,
    val committing: Boolean = false,
)

internal fun outlineRows(
    blocks: List<WorkspaceBlock>,
    collapsed: List<String> = emptyList(),
    ancestors: Set<String> = emptySet(),
): List<OutlineRow> {
    val siblings = blocks.groupBy { it.parentId }
    val stack = ArrayDeque<Triple<WorkspaceBlock, Int, Int>>()

    fun push(children: List<WorkspaceBlock>, depth: Int) {
        for (index in children.lastIndex downTo 0) stack.addLast(Triple(children[index], depth, index))
    }

    push(siblings[null].orEmpty(), 0)
    return buildList {
        while (stack.isNotEmpty()) {
            val (block, depth, index) = stack.removeLast()
            val children = siblings[block.id].orEmpty()
            val lastIndex = siblings.getValue(block.parentId).lastIndex
            add(OutlineRow(block, depth, children.isNotEmpty(), index > 0, index < lastIndex))
            if (block.id !in collapsed || block.id in ancestors) push(children, depth + 1)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OutlineView(
    blocks: List<WorkspaceBlock>,
    onOpenPage: (String) -> Unit,
    editor: JournalOutlineEditor?,
    structure: JournalStructureResult?,
    model: NoteViewModel,
    journalCompact: Boolean? = null,
    list: LazyListState = rememberLazyListState(),
    pinnedHeader: (@Composable () -> Unit)? = null,
    history: JournalHistory? = null,
    historyItems: LazyListScope.() -> Unit = {},
    header: @Composable () -> Unit,
) {
    val indentStep = when (journalCompact) {
        true -> 16.dp
        false -> 20.dp
        null -> journalIndentStep
    }
    val rowHeight = if (journalCompact == false) 42.dp else JournalRowHeight
    val textInset = if (journalCompact == false) 7.dp else JournalTextInset
    LaunchedEffect(editor?.session, editor?.pageId, blocks) {
        if (editor?.pageId != null) editor.controller.observeOutline(editor.session, editor.pageId, blocks)
    }
    DisposableEffect(editor?.session, editor?.date) {
        onDispose { if (editor != null) editor.controller.leaveLine(editor.session, editor.date) }
    }
    val readyBlock = remember(blocks) {
        blocks.lastOrNull { it.parentId == null }
            ?.takeIf { it.content.isEmpty() && it.taskStatus == null && blocks.none { block -> block.parentId == it.id } }
    }
    var collapsed by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var selectedIds by remember(editor?.session, editor?.date) { mutableStateOf(emptySet<String>()) }
    var menuId by remember(editor?.session, editor?.date) { mutableStateOf<String?>(null) }
    var rangeDrag by remember(editor?.session, editor?.date) { mutableStateOf<JournalRangeDrag?>(null) }
    var heldId by remember(editor?.session, editor?.date) { mutableStateOf<String?>(null) }
    var indentPreview by remember(editor?.session, editor?.date) { mutableStateOf<JournalIndentPreview?>(null) }
    var swipeHint by remember(editor?.session, editor?.date) { mutableStateOf<Pair<String, JournalSwipe>?>(null) }
    val hasSelection = selectedIds.isNotEmpty()
    BackHandler(enabled = hasSelection) { selectedIds = emptySet() }
    val focusFlow = remember(editor?.controller, editor?.session) { editor?.controller?.focusChanges(editor.session) }
    val focused = focusFlow?.collectAsStateWithLifecycle(null)?.value
    val byId = remember(blocks) { blocks.associateBy { it.id } }
    val ancestors = remember(byId, focused, selectedIds) {
        (selectedIds + listOfNotNull(focused)).flatMap { id ->
            generateSequence(byId[id]?.parentId) { byId[it]?.parentId }.toList()
        }.toSet()
    }
    LaunchedEffect(ancestors) {
        if (collapsed.any { it in ancestors }) collapsed = ArrayList(collapsed.filterNot { it in ancestors })
    }
    LaunchedEffect(editor?.pageId, structure) {
        if (structure != null && structure.outline.page.id == editor?.pageId && collapsed.isNotEmpty()) {
            val byId = structure.outline.blocks.associateBy { it.id }
            val parents = generateSequence(byId[structure.focusId]?.parentId) { byId[it]?.parentId }.toSet()
            if (collapsed.any(parents::contains)) collapsed = ArrayList(collapsed.filterNot(parents::contains))
        }
    }
    val rows = remember(blocks, collapsed, ancestors) { outlineRows(blocks, collapsed, ancestors) }
    LaunchedEffect(focused, rows.any { it.block.id == focused }) {
        val index = rows.indexOfFirst { it.block.id == focused }
        if (index >= 0) {
            val visibleItems = list.layoutInfo.visibleItemsInfo
            val stickyHeight = visibleItems.firstOrNull { it.key == "journal-active-day" }?.size ?: 0
            val focusedItem = visibleItems.firstOrNull { it.key == focused }
            if (focusedItem == null || focusedItem.offset < stickyHeight) {
                val headerCount = if (pinnedHeader == null) 1 else 2
                list.scrollToItem(index + headerCount, scrollOffset = -stickyHeight)
            }
        }
    }
    val linkColor = MaterialTheme.colorScheme.primary
    val linkCalendar = LocalWorkspaceCalendar.current
    val linkLocale = LocalConfiguration.current.locales[0]
    val guides = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val keyboardOpen by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val focusManager = LocalFocusManager.current
    val rowIndex = remember(rows) { rows.mapIndexed { index, row -> row.block.id to index }.toMap() }
    val selection = remember(blocks, selectedIds) { journalIndentSelection(blocks, selectedIds) }
    val structureFlow = remember(editor?.controller, editor?.session) { editor?.controller?.structureBusy(editor.session) }
    val structureBusy = structureFlow?.collectAsStateWithLifecycle(false)?.value == true

    val preview = indentPreview?.takeIf { candidate ->
        byId[candidate.roots.first()]?.let { it.parentId == candidate.originalParent } == true
    }
    LaunchedEffect(preview, indentPreview?.committing) {
        if (preview == null && indentPreview?.committing == true) indentPreview = null
    }
    val movingPreviewIds = remember(byId, preview?.roots) {
        val roots = preview?.roots.orEmpty()
        if (roots.isEmpty()) emptySet() else byId.keys.filterTo(mutableSetOf()) { id ->
            generateSequence(id) { byId[it]?.parentId }.any(roots::contains)
        }
    }

    fun validIndent(ids: Set<String>, increase: Boolean): JournalIndentSelection? {
        if (editor == null || structureBusy) return null
        val move = if (ids == selectedIds) selection else journalIndentSelection(blocks, ids)
        return move.takeIf { if (increase) it.canIndent else it.canOutdent }
    }

    fun applyIndent(ids: Set<String>, increase: Boolean) {
        if (editor == null) return
        val move = validIndent(ids, increase) ?: return
        editor.controller.changeIndent(editor.session, editor.date, move.roots, increase)
    }

    fun selectRange(anchor: String, y: Float) {
        val anchorIndex = rowIndex[anchor] ?: return
        val layout = list.layoutInfo
        val position = y + layout.viewportStartOffset
        val targetIndex = layout.visibleItemsInfo.asSequence()
            .mapNotNull { item -> (item.key as? String)?.let(rowIndex::get)?.let { it to item } }
            .minByOrNull { (_, item) -> abs(position - position.coerceIn(item.offset.toFloat(), (item.offset + item.size).toFloat())) }
            ?.first ?: return
        selectedIds = (minOf(anchorIndex, targetIndex)..maxOf(anchorIndex, targetIndex))
            .mapTo(mutableSetOf()) { rows[it].block.id }
    }

    LaunchedEffect(rangeDrag?.anchor, rows) {
        if (rangeDrag == null) return@LaunchedEffect
        val edge = with(density) { 54.dp.toPx() }
        val step = with(density) { 12.dp.toPx() }
        while (true) {
            withFrameNanos { }
            val drag = rangeDrag ?: break
            val height = list.layoutInfo.viewportSize.height.toFloat()
            val proximity = when {
                drag.y < edge -> ((drag.y - edge) / edge).coerceAtLeast(-1f)
                drag.y > height - edge -> ((drag.y - height + edge) / edge).coerceAtMost(1f)
                else -> 0f
            }
            if (proximity != 0f && list.scrollBy(step * proximity) != 0f) selectRange(drag.anchor, drag.y)
        }
    }

    val gestures = if (editor == null) Modifier else Modifier.journalOutlineGestures(
        blockAt = { point ->
            val layout = list.layoutInfo
            val position = point.y + layout.viewportStartOffset
            val item = layout.visibleItemsInfo.firstOrNull { position >= it.offset && position < it.offset + it.size }
            val row = (item?.key as? String)?.let(rowIndex::get)?.let(rows::get)
            val x = if (rtl) layout.viewportSize.width - point.x else point.x
            val handleStart = with(density) {
                (journalMargin + journalRowInset + indentStep * (row?.gutterLevels ?: 0)).toPx()
            }
            val rowStart = with(density) { journalMargin.toPx() }
            val textStart = handleStart + with(density) { (journalHandleWidth + journalContentGap).toPx() }
            val contentEnd = layout.viewportSize.width - with(density) {
                (journalMargin + journalRowInset + journalDisclosureWidth).toPx()
            }
            row?.block?.id?.takeIf { id ->
                if (focused == id) x >= rowStart && x < textStart
                else x >= handleStart && x <= contentEnd
            }
        },
        onPressed = { heldId = it },
        onHold = { id -> if (hasSelection) selectedIds = selectedIds + id else menuId = id },
        onHorizontal = { id, swipe ->
            if (indentPreview?.committing != true) {
                val increase = swipe?.right?.let { it != rtl }
                val ids = if (id in selectedIds) selectedIds else setOf(id)
                val move = increase?.let { validIndent(ids, it) }
                swipeHint = swipe?.let { id to it }
                indentPreview = if (swipe?.stage == JournalSwipeStage.Indent && move != null) {
                    JournalIndentPreview(move.roots.toSet(), byId[move.roots.first()]?.parentId, increase)
                } else null
            }
        },
        onHorizontalEnd = { id, swipe ->
            swipeHint = null
            val pending = indentPreview?.takeUnless { it.committing }
            if (pending != null && swipe?.stage == JournalSwipeStage.Indent) {
                indentPreview = pending.copy(committing = true)
                editor.controller.changeIndent(editor.session, editor.date, pending.roots.toList(), pending.increase) { saved ->
                    if (!saved) indentPreview = null
                }
            } else if (indentPreview?.committing != true) {
                indentPreview = null
                if (swipe?.stage == JournalSwipeStage.Secondary) menuId = id
            }
        },
        onRange = { id, y ->
            if (rangeDrag == null) {
                menuId = null
                focusManager.clearFocus()
                editor.controller.exit(editor.session)
            }
            rangeDrag = JournalRangeDrag(id, y)
            selectRange(id, y)
        },
        onRangeEnd = { rangeDrag = null },
    )

    val revealHistory = remember(history) { { history?.reveal(); Unit } }
    val endSwipe = if (history != null && !history.exhausted && !hasSelection && focused == null) {
        Modifier.revealJournalHistoryOnSwipe(list, revealHistory)
    } else Modifier
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize().then(gestures).then(endSwipe),
                state = list,
                contentPadding = PaddingValues(horizontal = journalMargin, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                if (pinnedHeader != null) stickyHeader(key = "journal-active-day") { pinnedHeader() }
                item("heading") { header() }
                items(rows, key = { it.block.id }) { row ->
                    val block = row.block
                    val isCollapsed = block.id in collapsed
                    val isSelected = block.id in selectedIds
                    val rowInteraction = remember { MutableInteractionSource() }
                    val hovered by rowInteraction.collectIsHoveredAsState()
                    val visualDepth = if (block.id in movingPreviewIds && preview != null) {
                        (row.depth + if (preview.increase) 1 else -1).coerceIn(0, maxVisibleIndent)
                    } else row.gutterLevels
                    val animatedIndent by animateDpAsState(
                        indentStep * visualDepth,
                        animationSpec = tween(135),
                        label = "Journal block indentation",
                    )
                    val highlight = when {
                        isSelected -> MaterialTheme.colorScheme.secondaryContainer
                        heldId == block.id || menuId == block.id || hovered -> MaterialTheme.colorScheme.surfaceContainerHigh
                        block.id == focused -> MaterialTheme.colorScheme.surfaceContainerLow
                        else -> null
                    }
                    val background = if (highlight == null) Modifier else Modifier.background(highlight, RoundedCornerShape(8.dp))
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = rowHeight).then(background)
                            .hoverable(rowInteraction, enabled = editor != null)
                            .drawBehind {
                                val indent = animatedIndent.toPx()
                                if (indent > 0f) {
                                    val start = indent - 2.dp.toPx()
                                    val end = indent + 5.dp.toPx()
                                    val y = rowHeight.toPx() / 2f
                                    val startX = if (rtl) size.width - start else start
                                    val endX = if (rtl) size.width - end else end
                                    drawLine(guides, Offset(startX, y), Offset(endX, y), strokeWidth = 1.5.dp.toPx())
                                }
                            }
                            .padding(start = journalRowInset + indentStep * row.gutterLevels, end = journalRowInset)
                            .semantics { if (isSelected) selected = true },
                        verticalAlignment = Alignment.Top,
                    ) {
                        val rowFlow = remember(editor?.controller, editor?.session, block.id) {
                            editor?.controller?.rowState(editor.session, block.id)
                        }
                        val state = rowFlow?.collectAsStateWithLifecycle(null)?.value
                        val edit = state?.edit
                        val isReadyLine = editor != null && readyBlock?.id == block.id
                        fun toggle() {
                            selectedIds = if (isSelected) selectedIds - block.id else selectedIds + block.id
                        }
                        // Translate only the affected content. The measured row and list offsets stay fixed during the drag.
                        val translation = Modifier.graphicsLayer {
                            val direction = if (rtl) -1 else 1
                            translationX = (animatedIndent - indentStep * row.gutterLevels).toPx() * direction
                        }
                        Row(
                            Modifier.weight(1f).then(translation),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(journalContentGap),
                        ) {
                            if (editor == null) {
                                Text("•", Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                JournalBlockMenu(
                                    editor, row, state, menuId == block.id, { menuId = if (it) block.id else null },
                                    selected = isSelected,
                                    editing = block.id == focused,
                                    onTap = { if (hasSelection) toggle() else menuId = block.id },
                                    onSelect = {
                                        focusManager.clearFocus()
                                        editor.controller.exit(editor.session)
                                        toggle()
                                        menuId = null
                                    },
                                    onIndent = { applyIndent(setOf(block.id), it) },
                                )
                            }
                            if (editor != null && state?.focused == true && edit != null) {
                                EditingJournalBlock(
                                    editor, block.id, edit, state,
                                    readyLine = isReadyLine,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                val editLabel = stringResource(if (hasSelection) R.string.journal_select_block else R.string.journal_edit_block)
                                val actionsLabel = stringResource(R.string.journal_block_actions)
                                val blockModifier = if (editor == null) Modifier else Modifier.heightIn(min = rowHeight)
                                    .semantics {
                                        onLongClick(actionsLabel) {
                                            menuId = block.id
                                            true
                                        }
                                    }
                                    .clickable(interactionSource = null, indication = null, onClickLabel = editLabel) {
                                        if (hasSelection) toggle()
                                        else editor.pageId?.let { editor.controller.begin(editor.session, it, editor.date, block) }
                                    }
                                Column(Modifier.weight(1f).then(blockModifier).padding(vertical = textInset), verticalArrangement = Arrangement.Center) {
                                    val style = journalBlockTextStyle()
                                    val content = edit?.value?.text ?: block.content
                                    if (isReadyLine && content.isEmpty()) {
                                        Text(stringResource(R.string.journal_capture), Modifier.fillMaxWidth(), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else if (block.links.isEmpty() || content != block.content) Text(content, Modifier.fillMaxWidth(), style = style)
                                    else Text(
                                        buildAnnotatedString {
                                            var end = 0
                                            for (link in block.links) {
                                                val start = link.startUtf16.toInt()
                                                append(content.substring(end, start))
                                                end = link.endUtf16.toInt()
                                                val label = link.journalDate?.let {
                                                    "[[${linkCalendar.formatDay(LocalDate.parse(it), linkLocale, "yMMMd")}]]"
                                                } ?: content.substring(start, end)
                                                val labelStart = length
                                                append(label)
                                                addLink(
                                                    LinkAnnotation.Clickable(
                                                        tag = link.pageId,
                                                        styles = TextLinkStyles(style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                                                        linkInteractionListener = { if (hasSelection) toggle() else onOpenPage(link.pageId) },
                                                    ), labelStart, length,
                                                )
                                            }
                                            append(content.substring(end))
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                        style = style,
                                    )
                                    if (edit != null && (edit.saveProblem != null || edit.recoveryProblem != null)) JournalEditProblem(edit)
                                    else if (state?.problem != null) {
                                        Text(stringResource(R.string.journal_structure_failed), color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                        Box(
                            Modifier.width(journalDisclosureWidth).height(rowHeight),
                            contentAlignment = Alignment.Center,
                        ) {
                            val hint = swipeHint?.takeIf { it.first == block.id }?.second
                            if (hint != null) {
                                val increase = hint.right != rtl
                                val ids = if (isSelected) selectedIds else setOf(block.id)
                                val valid = hint.stage == JournalSwipeStage.Secondary || validIndent(ids, increase) != null
                                JournalSwipeIndicator(hint, increase, valid)
                            } else if (row.hasChildren) {
                                val description = stringResource(if (isCollapsed) R.string.workspace_expand_block else R.string.workspace_collapse_block)
                                Box(
                                    Modifier.size(28.dp).clickable(
                                        enabled = !hasSelection,
                                        onClickLabel = description,
                                    ) {
                                        if (!isCollapsed && block.id in ancestors && editor != null) editor.controller.exit(editor.session)
                                        collapsed = ArrayList(if (isCollapsed) collapsed - block.id else collapsed + block.id)
                                    }.semantics { contentDescription = description },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painterResource(R.drawable.workspace_down), null,
                                        Modifier.size(18.dp).rotate(if (!isCollapsed) 0f else if (rtl) 90f else -90f),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                if (editor != null && readyBlock == null && !hasSelection) {
                    item("journal-ready-line") { JournalReadyLine(editor, firstBlock = journalCompact != null && blocks.isEmpty()) }
                }
                historyItems()
                if (history != null && !history.exhausted && !hasSelection) {
                    item("journal-previous-days") {
                        TextButton(onClick = revealHistory, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(if (history.failed) R.string.journal_history_retry else R.string.journal_previous_days))
                        }
                    }
                }
                if (hasSelection) item("journal-selection-space") { Spacer(Modifier.height(54.dp)) }
            }
            if (hasSelection && rangeDrag == null) {
                JournalSelectionBar(
                    selectedIds.size, !structureBusy && selection.canIndent, !structureBusy && selection.canOutdent,
                    onIndent = { applyIndent(selectedIds, it) },
                    onClear = { selectedIds = emptySet() },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        val activeBlock = focused?.let(byId::get)
        if (editor != null && activeBlock != null && keyboardOpen && !hasSelection) {
            val move = remember(blocks, activeBlock.id) { journalIndentSelection(blocks, setOf(activeBlock.id)) }
            key(editor.session, activeBlock.id) {
                JournalKeyboardTools(
                    editor = editor,
                    block = activeBlock,
                    model = model,
                    enabled = !structureBusy,
                    canIndent = move.canIndent,
                    canOutdent = move.canOutdent,
                    onIndent = { applyIndent(setOf(activeBlock.id), it) },
                )
            }
        }
    }
}

@Composable
private fun JournalSwipeIndicator(swipe: JournalSwipe, increase: Boolean, valid: Boolean) {
    val active = valid && swipe.stage != JournalSwipeStage.Reveal
    val tint = when {
        active -> MaterialTheme.colorScheme.onPrimaryContainer
        valid -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    }
    val fill = if (active) Modifier.background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(8.dp)) else Modifier
    Box(Modifier.size(28.dp).then(fill), contentAlignment = Alignment.Center) {
        if (swipe.stage == JournalSwipeStage.Secondary) {
            Text("⋯", color = tint, style = MaterialTheme.typography.titleMedium)
        } else {
            Icon(painterResource(if (increase) R.drawable.outline_indent else R.drawable.outline_outdent), null, Modifier.size(19.dp), tint)
        }
    }
}

@Composable
private fun JournalSelectionBar(
    count: Int,
    canIndent: Boolean,
    canOutdent: Boolean,
    onIndent: (Boolean) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier,
) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), tonalElevation = 2.dp, shadowElevation = 1.dp) {
        Row(
            Modifier.padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.journal_selected_count, count), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            TextButton(onClick = { onIndent(true) }, enabled = canIndent) { Text(stringResource(R.string.journal_indent_short)) }
            TextButton(onClick = { onIndent(false) }, enabled = canOutdent) { Text(stringResource(R.string.journal_outdent_short)) }
            TextButton(onClick = onClear) { Text(stringResource(R.string.journal_selection_clear)) }
        }
    }
}

@Composable
private fun JournalReadyLine(editor: JournalOutlineEditor, firstBlock: Boolean = false) {
    val line by remember(editor.controller, editor.session, editor.date) {
        editor.controller.lineState(editor.session, editor.date)
    }.collectAsStateWithLifecycle(null)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = JournalRowHeight)
                .clickable(enabled = line == null || line?.problem != null) {
                    editor.controller.startLine(editor.session, editor.date)
                }.padding(horizontal = journalRowInset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.width(journalHandleWidth), contentAlignment = Alignment.Center) {
                Text("+", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            }
            Text(
                stringResource(if (firstBlock) R.string.journal_first_block else R.string.journal_capture),
                color = color,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        if (line?.problem != null) {
            Text(stringResource(R.string.journal_start_failed), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun JournalBlockMenu(
    editor: JournalOutlineEditor,
    row: OutlineRow,
    state: JournalRowState?,
    expanded: Boolean,
    onExpanded: (Boolean) -> Unit,
    selected: Boolean,
    editing: Boolean,
    onTap: () -> Unit,
    onSelect: () -> Unit,
    onIndent: (Boolean) -> Unit,
) {
    val label = stringResource(R.string.journal_block_actions)
    val selectLabel = stringResource(R.string.journal_select_block)
    val indentLabel = stringResource(R.string.journal_indent)
    val outdentLabel = stringResource(R.string.journal_outdent)
    val moveUpLabel = stringResource(R.string.journal_move_up)
    val moveDownLabel = stringResource(R.string.journal_move_down)
    val insertLabel = stringResource(R.string.journal_insert_after)
    val canChange = state?.structuring != true && state?.edit?.let {
        it.saveProblem != null || it.recoveryProblem != null || it.discarding
    } != true
    Box {
        Box(
            Modifier.width(journalHandleWidth).height(JournalRowHeight)
                .clickable(interactionSource = null, indication = null, onClick = onTap)
                .semantics {
                    contentDescription = label
                    onLongClick(label) {
                        onExpanded(true)
                        true
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val bulletColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            val marker = when (row.block.taskStatus) {
                "done" -> "✓"
                "cancelled" -> "×"
                "doing" -> "◐"
                "todo" -> "□"
                else -> if (selected) "●" else "•"
            }
            val handle = if (editing) Modifier.background(
                MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(6.dp),
            ) else Modifier
            Box(Modifier.size(24.dp).then(handle), contentAlignment = Alignment.Center) {
                Text(marker, color = bulletColor, style = MaterialTheme.typography.titleMedium)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { onExpanded(false) }) {
            val perform: (JournalBlockAction) -> Unit = {
                onExpanded(false)
                editor.controller.changeStructure(editor.session, row.block.id, it, editor.date)
            }
            JournalBlockMenuItem(selectLabel, canChange, onSelect)
            JournalBlockMenuItem(indentLabel, canChange && row.canMoveUp) {
                onExpanded(false)
                onIndent(true)
            }
            JournalBlockMenuItem(outdentLabel, canChange && row.block.parentId != null) {
                onExpanded(false)
                onIndent(false)
            }
            JournalBlockMenuItem(moveUpLabel, canChange && row.canMoveUp) { perform(JournalBlockAction.MOVE_UP) }
            JournalBlockMenuItem(moveDownLabel, canChange && row.canMoveDown) { perform(JournalBlockAction.MOVE_DOWN) }
            JournalBlockMenuItem(insertLabel, canChange) { perform(JournalBlockAction.INSERT_AFTER) }
        }
    }
}

@Composable
private fun JournalBlockMenuItem(label: String, enabled: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, enabled = enabled, onClick = onClick)
}

@Composable
private fun WorkspaceLoadStatus(result: GraphResult<*>?, onRetry: () -> Unit) {
    if (result == null) Text(stringResource(R.string.workspace_loading))
    else if (result is GraphResult.Failed) {
        Text(stringResource(R.string.workspace_load_failed), color = MaterialTheme.colorScheme.error)
        TextButton(onClick = onRetry) { Text(stringResource(R.string.retry_open)) }
    }
}

@Composable
internal fun WorkspaceHeading(label: String) {
    Text(label, style = MaterialTheme.typography.headlineMedium.copy(textDirection = TextDirection.Content),
        modifier = Modifier.semantics { heading() })
}
