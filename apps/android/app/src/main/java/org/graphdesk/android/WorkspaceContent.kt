package org.graphdesk.android

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
    val todayLabel = stringResource(R.string.journal_today)
    val yesterdayLabel = stringResource(R.string.journal_yesterday)
    val tomorrowLabel = stringResource(R.string.journal_tomorrow)
    val dateParts = remember(date, today, locale, calendar, todayLabel, yesterdayLabel, tomorrowLabel) {
        JournalFormatDateParts(date, today, calendar, locale, todayLabel, yesterdayLabel, tomorrowLabel)
    }
    val exitJournalEditing: () -> Unit = {
        focusManager.clearFocus()
        model.journalEdits.leaveLine(session, date.toString())
        model.journalEdits.exit(session)
    }
    val openDatePicker: () -> Unit = {
        exitJournalEditing()
        chooseDate = true
    }
    val chooseToday: () -> Unit = {
        exitJournalEditing()
        selectedDate = null
        chooseDate = false
    }
    var retry by remember { mutableLongStateOf(0L) }
    var result by remember(session, date) { mutableStateOf<GraphResult<WorkspaceOutline?>?>(null) }
    val refresh by remember(model, session) { model.journalEdits.refreshes(session) }.collectAsStateWithLifecycle(null)
    LaunchedEffect(session, date, refresh?.structure) {
        refresh?.structure?.outline?.takeIf { it.page.journalDate == date.toString() && result is GraphResult.Ok }?.let {
            result = GraphResult.Ok(it)
        }
    }
    LaunchedEffect(session, date, recoveredDraftRevision, refresh?.revision, retry) {
        val loaded = model.workspaceJournal(session, date.toString())
        if (loaded is GraphResult.Ok || result !is GraphResult.Ok) result = loaded
    }

    val outline = (result as? GraphResult.Ok)?.value
    val blockEditor = if (refresh?.ready == true && result is GraphResult.Ok)
        JournalOutlineEditor(model.journalEdits, session, date.toString(), outline?.page?.id) else null
    key(date) {
        OutlineView(
            outline?.blocks.orEmpty(), onOpenPage, blockEditor, refresh?.structure, model,
            header = {
                val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
                Column(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(metrics.toolsMarginTop))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (metrics.mobile) 3.dp else 6.dp),
                    ) {
                        Text(
                            stringResource(R.string.journal),
                            style = journalHeadingTextStyle(),
                            modifier = Modifier.weight(1f).semantics { heading() },
                        )
                        JournalToolButton(
                            onClick = chooseToday,
                            icon = R.drawable.journal_calendar,
                            label = stringResource(R.string.journal_today),
                            outline = true,
                            height = 40.dp,
                            horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                            iconSize = 21.dp,
                        )
                        JournalToolButton(
                            onClick = openDatePicker,
                            icon = R.drawable.journal_down,
                            contentDescription = stringResource(R.string.journal_calendar),
                            height = 40.dp,
                            minWidth = 40.dp,
                            horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                            iconSize = 21.dp,
                        )
                    }
                    Spacer(Modifier.height(metrics.toolsMarginBottom))
                    JournalDateCard(
                        title = dateParts.first,
                        secondary = dateParts.second,
                        onClick = openDatePicker,
                    )
                    Spacer(Modifier.height(metrics.listTopPadding))
                    JournalEditRecovery(session, model.journalEdits, onOpenPage)
                    JournalDraftRecovery(editor, model, locale, calendar)
                    if (result !is GraphResult.Ok) WorkspaceLoadStatus(result, onRetry = { retry++ })
                }
            },
        )
    }
    if (chooseDate) JournalDayPicker(date, today, onSelect = { chosen ->
        selectedDate = chosen.takeUnless { it == today }?.toString()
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
        Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.workspace_back)) }
            if (outline != null) {
                WorkspaceHeading(outline.page.calendarTitle(LocalWorkspaceCalendar.current, LocalConfiguration.current.locales[0]))
                if (outline.blocks.isEmpty() && blockEditor == null) Text(stringResource(R.string.workspace_empty_page))
            } else WorkspaceLoadStatus(result, onRetry = { retry++ })
        }
    })
}

private data class OutlineRow(
    val block: WorkspaceBlock, val depth: Int, val hasChildren: Boolean, val canMoveUp: Boolean, val canMoveDown: Boolean,
)

private data class JournalRangeDrag(val anchor: String, val y: Float)

private data class JournalIndentPreview(
    val roots: Set<String>,
    val originalParent: String?,
    val increase: Boolean,
    val committing: Boolean = false,
)

@Composable
private fun OutlineView(
    blocks: List<WorkspaceBlock>,
    onOpenPage: (String) -> Unit,
    editor: JournalOutlineEditor?,
    structure: JournalStructureResult?,
    model: NoteViewModel,
    header: @Composable () -> Unit,
) {
    LaunchedEffect(editor?.session, editor?.pageId, blocks) {
        if (editor?.pageId != null) editor.controller.observeOutline(editor.session, editor.pageId, blocks)
    }
    DisposableEffect(editor?.session, editor?.date) {
        onDispose { if (editor != null) editor.controller.leaveLine(editor.session, editor.date) }
    }
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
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
    val visuallySelected: Set<String> = remember(blocks, byId, selectedIds) {
        if (selectedIds.isEmpty()) emptySet() else blocks.mapNotNullTo(mutableSetOf<String>()) { block ->
            block.id.takeIf {
                block.id in selectedIds || generateSequence(block.parentId) { byId[it]?.parentId }.any(selectedIds::contains)
            }
        }
    }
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
    val rows = remember(blocks, collapsed, ancestors) {
        val siblings = blocks.groupBy { it.parentId }
        val indexes = siblings.values.flatMap { group -> group.mapIndexed { index, block -> block.id to (index to group.lastIndex) } }.toMap()
        val stack = ArrayDeque<Pair<WorkspaceBlock, Int>>()
        siblings[null].orEmpty().asReversed().forEach { stack.addLast(it to 0) }
        buildList {
            while (stack.isNotEmpty()) {
                val (block, depth) = stack.removeLast()
                val children = siblings[block.id].orEmpty()
                val (index, lastIndex) = indexes.getValue(block.id)
                add(OutlineRow(block, depth, children.isNotEmpty(), index > 0, index < lastIndex))
                if (block.id !in collapsed || block.id in ancestors) children.asReversed().forEach { stack.addLast(it to depth + 1) }
            }
        }
    }
    val list = rememberLazyListState()
    LaunchedEffect(focused, rows.any { it.block.id == focused }) {
        val index = rows.indexOfFirst { it.block.id == focused }
        if (index >= 0 && list.layoutInfo.visibleItemsInfo.none { it.key == focused }) list.scrollToItem(index + 1)
    }
    val linkColor = palette.accent
    val linkCalendar = LocalWorkspaceCalendar.current
    val linkLocale = LocalConfiguration.current.locales[0]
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
            val rowStart = with(density) { (metrics.pagePadding - metrics.rowShift).toPx() }
            val level = row?.depth?.coerceAtMost(metrics.maxIndent) ?: 0
            val handleStart = rowStart + with(density) { (metrics.step * level).toPx() }
            val dotWidth = with(density) { metrics.dotWidth.toPx() }
            val checkWidth = if (row?.block?.taskStatus != null) with(density) { metrics.checkWidth.toPx() } else 0f
            val textStart = handleStart + dotWidth + checkWidth
            val contentEnd = layout.viewportSize.width - with(density) {
                (metrics.pagePadding + metrics.disclosureWidth).toPx()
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

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize().then(gestures),
                state = list,
                contentPadding = PaddingValues(top = 0.dp, bottom = metrics.listBottomPadding),
            ) {
                item("heading") {
                    Box(Modifier.fillMaxWidth().padding(horizontal = metrics.pagePadding)) { header() }
                }
                items(rows, key = { it.block.id }) { row ->
                    val block = row.block
                    val gutterLevels = row.depth.coerceAtMost(metrics.maxIndent)
                    val isCollapsed = block.id in collapsed
                    val isSelected = block.id in selectedIds
                    val shownSelected = block.id in visuallySelected
                    val rowInteraction = remember { MutableInteractionSource() }
                    val hovered by rowInteraction.collectIsHoveredAsState()
                    val visualDepth = if (block.id in movingPreviewIds && preview != null) {
                        (row.depth + if (preview.increase) 1 else -1).coerceIn(0, metrics.maxIndent)
                    } else gutterLevels
                    val animatedIndent by animateDpAsState(
                        metrics.step * visualDepth,
                        animationSpec = tween(135),
                        label = "Journal block indentation",
                    )
                    val isEditing = editor != null && block.id == focused
                    val highlight = when {
                        shownSelected -> palette.buttonActiveFill
                        isEditing -> palette.activeEditRow
                        heldId == block.id || menuId == block.id || hovered -> palette.buttonHoverFill
                        else -> null
                    }
                    val nonFirstRoot = row.depth == 0 && row.canMoveUp
                    val corner = if (nonFirstRoot) 0.dp else if (shownSelected) 10.dp else 9.dp
                    val background = if (highlight == null) Modifier else Modifier.background(highlight, RoundedCornerShape(corner))
                    Box(
                        Modifier.fillMaxWidth().padding(
                            start = metrics.pagePadding - metrics.rowShift,
                            end = metrics.pagePadding,
                        ),
                    ) {
                        Row(
                            Modifier.fillMaxWidth()
                                .padding(top = if (nonFirstRoot) metrics.rootGap else 0.dp)
                                .then(background)
                                .drawBehind {
                                    if (nonFirstRoot) {
                                        drawLine(
                                            palette.divider,
                                            Offset(0f, 0f), Offset(size.width, 0f),
                                            strokeWidth = 1.dp.toPx(),
                                        )
                                    }
                                    val railWidth = 1.dp.toPx()
                                    for (i in 0 until visualDepth) {
                                        val offset = 20.dp.toPx() + i * metrics.step.toPx()
                                        val x = if (rtl) size.width - offset - railWidth / 2f else offset
                                        drawLine(
                                            palette.rowRail,
                                            Offset(x, 0f), Offset(x, size.height),
                                            strokeWidth = railWidth,
                                        )
                                    }
                                }
                                .padding(top = if (nonFirstRoot) metrics.rootPadTop else 0.dp)
                                .hoverable(rowInteraction, enabled = editor != null)
                                .padding(start = metrics.step * gutterLevels)
                                .semantics { if (shownSelected) selected = true },
                            verticalAlignment = Alignment.Top,
                        ) {
                            val rowFlow = remember(editor?.controller, editor?.session, block.id) {
                                editor?.controller?.rowState(editor.session, block.id)
                            }
                            val state = rowFlow?.collectAsStateWithLifecycle(null)?.value
                            val edit = state?.edit
                            val isReadyLine = editor != null && readyBlock?.id == block.id
                            val done = block.taskStatus == "done"
                            val taskStatus = block.taskStatus
                            fun toggle() {
                                selectedIds = if (isSelected) selectedIds - block.id else selectedIds + block.id
                            }
                            // Translate only the affected content. The measured row and list offsets stay fixed during the drag.
                            val translation = Modifier.graphicsLayer {
                                val direction = if (rtl) -1 else 1
                                translationX = (animatedIndent - metrics.step * gutterLevels).toPx() * direction
                            }
                            Row(
                                Modifier.weight(1f).then(translation),
                                verticalAlignment = Alignment.Top,
                            ) {
                                if (editor == null) {
                                    Box(
                                        Modifier.width(metrics.dotWidth).height(metrics.checkHeight),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        JournalBulletDot(
                                            root = row.depth == 0,
                                            hasChildren = row.hasChildren,
                                            folded = isCollapsed,
                                            selected = shownSelected,
                                        )
                                    }
                                } else {
                                    JournalBlockMenu(
                                        editor, row, state, menuId == block.id, { menuId = if (it) block.id else null },
                                        selected = shownSelected,
                                        folded = isCollapsed,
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
                                if (taskStatus != null) JournalTaskCheck(taskStatus)
                                if (editor != null && state?.focused == true && edit != null) {
                                    EditingJournalBlock(
                                        editor, block.id, edit, state,
                                        readyLine = isReadyLine,
                                        modifier = Modifier.weight(1f),
                                        root = row.depth == 0,
                                        done = done,
                                    )
                                } else {
                                    val editLabel = stringResource(if (hasSelection) R.string.journal_select_block else R.string.journal_edit_block)
                                    val actionsLabel = stringResource(R.string.journal_block_actions)
                                    val blockModifier = if (editor == null) Modifier else Modifier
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
                                    Column(
                                        Modifier.weight(1f).then(blockModifier).padding(vertical = metrics.pad),
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        val baseStyle = journalBlockTextStyle(root = row.depth == 0, done = done)
                                        val style = if (shownSelected && !done) baseStyle.copy(color = palette.accent) else baseStyle
                                        val content = edit?.value?.text ?: block.content
                                        if (isReadyLine && content.isEmpty()) {
                                            Text(
                                                stringResource(R.string.journal_new_note),
                                                Modifier.fillMaxWidth(),
                                                style = style.copy(color = palette.bulletDot),
                                            )
                                        } else if (block.links.isEmpty() || content != block.content) {
                                            Text(content, Modifier.fillMaxWidth(), style = style)
                                        } else {
                                            Text(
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
                                        }
                                        if (edit != null && (edit.saveProblem != null || edit.recoveryProblem != null)) JournalEditProblem(edit)
                                        else if (state?.problem != null) {
                                            Text(stringResource(R.string.journal_structure_failed), color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                            Box(
                                Modifier.width(metrics.disclosureWidth).height(metrics.checkHeight),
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
                                            painterResource(R.drawable.journal_down), null,
                                            Modifier.size(18.dp).rotate(if (!isCollapsed) 0f else if (rtl) 90f else -90f),
                                            tint = if (shownSelected) palette.accent else palette.navIdleText,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (editor != null && readyBlock == null && !hasSelection) {
                    item("journal-ready-line") {
                        Box(Modifier.fillMaxWidth().padding(horizontal = metrics.pagePadding)) {
                            JournalReadyLine(editor)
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
                    modifier = Modifier.align(Alignment.BottomCenter).padding(
                        horizontal = if (metrics.mobile) 9.dp else 14.dp,
                        vertical = 8.dp,
                    ),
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
    val palette = LocalJournalColors.current
    val active = valid && swipe.stage != JournalSwipeStage.Reveal
    val tint = when {
        active -> palette.accent
        valid -> palette.toolsText
        else -> palette.toolsText.copy(alpha = 0.45f)
    }
    val fill = if (active) Modifier.background(palette.toolsActiveFill, RoundedCornerShape(8.dp)) else Modifier
    Box(Modifier.size(28.dp).then(fill), contentAlignment = Alignment.Center) {
        if (swipe.stage == JournalSwipeStage.Secondary) {
            Text("⋯", color = tint, style = MaterialTheme.typography.titleMedium)
        } else {
            Icon(
                painterResource(if (increase) R.drawable.journal_indent else R.drawable.journal_outdent),
                null, Modifier.size(19.dp), tint,
            )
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
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val padding = if (metrics.mobile) 5.dp else 8.dp
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(metrics.actionBarRadius),
        color = palette.actionBarBackground,
        contentColor = palette.bodyText,
        tonalElevation = 0.dp,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, palette.actionBarBorder),
    ) {
        Row(
            Modifier.padding(horizontal = padding, vertical = padding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                stringResource(R.string.journal_selected_count, count),
                Modifier.weight(1f).padding(start = 8.dp),
                style = journalButtonTextStyle(palette.bodyText),
                color = palette.bodyText,
            )
            JournalToolButton(
                onClick = { onIndent(true) },
                label = stringResource(R.string.journal_indent_short),
                enabled = canIndent,
                height = 44.dp,
                minWidth = metrics.actionButtonMinWidth,
                horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                color = palette.actionBarText,
            )
            JournalToolButton(
                onClick = { onIndent(false) },
                label = stringResource(R.string.journal_outdent_short),
                enabled = canOutdent,
                height = 44.dp,
                minWidth = metrics.actionButtonMinWidth,
                horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                color = palette.actionBarText,
            )
            JournalToolButton(
                onClick = onClear,
                label = stringResource(R.string.journal_selection_clear),
                height = 44.dp,
                minWidth = metrics.actionButtonMinWidth,
                horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                color = palette.actionBarText,
            )
        }
    }
}

@Composable
private fun JournalReadyLine(editor: JournalOutlineEditor) {
    val palette = LocalJournalColors.current
    val line by remember(editor.controller, editor.session, editor.date) {
        editor.controller.lineState(editor.session, editor.date)
    }.collectAsStateWithLifecycle(null)
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 40.dp)
                .clickable(enabled = line == null || line?.problem != null) {
                    editor.controller.startLine(editor.session, editor.date)
                }.padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                painterResource(R.drawable.journal_plus), null,
                Modifier.size(21.dp), tint = palette.accent,
            )
            Spacer(Modifier.width(7.dp))
            Text(
                stringResource(R.string.journal_first_note),
                style = journalButtonTextStyle(palette.accent),
                color = palette.accent,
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
    folded: Boolean,
    onTap: () -> Unit,
    onSelect: () -> Unit,
    onIndent: (Boolean) -> Unit,
) {
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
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
            Modifier.width(metrics.dotWidth).height(metrics.checkHeight)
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
            JournalBulletDot(
                root = row.depth == 0,
                hasChildren = row.hasChildren,
                folded = folded,
                selected = selected,
            )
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
