package org.graphdesk.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.PinnableContainer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.graphdesk.ffi.JournalBlockAction
import org.graphdesk.ffi.JournalStructureResult
import org.graphdesk.ffi.JournalTaskPriority
import org.graphdesk.ffi.JournalTaskState
import org.graphdesk.ffi.WorkspaceBlock
import org.graphdesk.ffi.WorkspaceBlockHit
import org.graphdesk.ffi.WorkspaceLink
import org.graphdesk.ffi.WorkspaceOutline
import org.graphdesk.ffi.WorkspacePage
import org.graphdesk.ffi.WorkspacePageCatalogEntry
import org.graphdesk.ffi.MobileScheduledHabits

private fun journalDayNavigationAllowed(
    session: SessionId,
    workspace: NoteScreenState,
    edits: JournalBlockEditState?,
    capture: JournalSession?,
): Boolean =
    workspace is NoteScreenState.Available && workspace.editor?.key?.sessionId == session &&
        !workspace.changingGraph && !workspace.editorFrozen &&
        edits != null && edits.session == session && !edits.blocksGraphChange && !edits.historyControls().busy &&
        capture != null && capture.session == session && capture.ready && !capture.blocksGraphChange &&
        capture.work == null && capture.recoveryProblem == null

@Composable
internal fun JournalScreen(
    editor: NoteEditor,
    model: NoteViewModel,
    onOpenPage: (String) -> Unit,
    onOpenBlock: (String, String) -> Unit = { page, _ -> onOpenPage(page) },
    onMenuSwipe: (() -> Unit)? = null,
    onOpenHabits: (() -> Unit)? = null,
    compact: Boolean = false,
    onCompactChange: ((Boolean) -> Unit)? = null,
    onDailyTemplate: (() -> Unit)? = null,
) {
    var habitZone by remember { mutableStateOf(ZoneId.systemDefault()) }
    var today by remember { mutableStateOf(LocalDate.now(habitZone)) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                habitZone = ZoneId.systemDefault()
                today = LocalDate.now(habitZone)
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
    var pickerDate by rememberSaveable(session.value) { mutableStateOf<String?>(null) }
    var hideCompleted by rememberSaveable(session.value) { mutableStateOf(false) }
    var filterMode by rememberSaveable(session.value) { mutableStateOf(JournalTaskFilter.All.name) }
    val filter = JournalFilter(JournalTaskFilter.valueOf(filterMode), hideCompleted)
    var navigation by remember { mutableLongStateOf(0L) }
    val date = selectedDate?.let(LocalDate::parse) ?: today
    fun selectDay(chosen: LocalDate) {
        navigation++
        selectedDate = chosen.takeUnless { it == today }?.toString()
        chooseDate = false
    }
    val locale = LocalConfiguration.current.locales[0]
    val calendar = LocalWorkspaceCalendar.current
    val todayLabel = stringResource(R.string.journal_today)
    val yesterdayLabel = stringResource(R.string.journal_yesterday)
    val tomorrowLabel = stringResource(R.string.journal_tomorrow)
    val context = LocalContext.current
    val graph = editor.note.graphId.value
    val preferences = remember(context) { JournalPreferences(context.applicationContext) }
    var settings by remember(graph, preferences) { mutableStateOf(preferences.read(graph)) }
    val habitRevision = if (settings.scheduledHabits) {
        model.habits.revision.collectAsStateWithLifecycle().value
    } else null
    val timePreferences = remember(context) { TimeReportPreferences(context.applicationContext) }
    var timeZone by remember(timePreferences) { mutableStateOf(timePreferences.read().zone()) }
    LaunchedEffect(owner, timePreferences) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            timeZone = timePreferences.read().zone()
        }
    }
    val focusManager = LocalFocusManager.current
    key(session, date, navigation) {
        val anchor = date.toString()
        val anchorIsToday = date == today
        var toolsRevealed by rememberSaveable(anchor) { mutableStateOf(false) }
        val list = rememberLazyListState()
        val coroutineScope = rememberCoroutineScope()
        var todayReturn by remember(list) { mutableStateOf<Job?>(null) }
        fun cancelTodayReturn() {
            todayReturn?.cancel()
            todayReturn = null
        }
        DisposableEffect(list) { onDispose { cancelTodayReturn() } }
        fun returnToToday() {
            cancelTodayReturn()
            toolsRevealed = false
            if (anchorIsToday) {
                todayReturn = coroutineScope.launch {
                    try {
                        list.animateScrollToItem(0)
                    } catch (_: CancellationException) {
                        // A new user gesture owns the list; leave the reader in control.
                    }
                }
            } else if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 &&
                !list.canScrollBackward) {
                selectedDate = null
                navigation++
            } else {
                todayReturn = coroutineScope.launch {
                    try {
                        list.animateScrollToItem(0)
                    } catch (_: CancellationException) {
                        return@launch
                    }
                    selectedDate = null
                    navigation++
                }
            }
        }
        val refresh by remember(model, session) { model.journalEdits.refreshes(session) }.collectAsStateWithLifecycle(null)
        // Refreshes (including autosave on Today) must not steal history from an older day.
        DisposableEffect(session, anchor, refresh?.ready) {
            if (refresh?.ready == true) model.journalEdits.setActiveHistoryDate(session, anchor)
            onDispose { model.journalEdits.clearActiveHistory(session) }
        }
        val historyState = remember { mutableStateOf(JournalHistory(anchor)) }
        val outlineDays by remember(historyState) { derivedStateOf { historyState.value.outlines } }
        val canRevealHistory by remember(historyState) { derivedStateOf { historyState.value.canReveal } }
        var historyProblem by remember { mutableStateOf<GraphProblem?>(null) }
        var anchorReady by remember { mutableStateOf(false) }
        var historyRetry by remember { mutableLongStateOf(0L) }
        var jumpToHistory by remember { mutableStateOf(false) }
        // The lazy list restores its index before the first database read. Keep
        // only position and day count (never block text) across navigation.
        var revealedCount by rememberSaveable(anchor) { mutableIntStateOf(0) }
        val returnPosition = remember(list) { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }
        var restoring by remember(list) { mutableStateOf(returnPosition != (0 to 0)) }
        LaunchedEffect(anchorReady, outlineDays.size, historyState.value.canReveal, historyProblem) {
            if (!anchorReady) return@LaunchedEffect
            if (restoring && outlineDays.size < revealedCount && historyState.value.canReveal && historyProblem == null) {
                historyState.value = historyState.value.reveal()
                return@LaunchedEffect
            }
            if (restoring) {
                list.scrollToItem(returnPosition.first, returnPosition.second)
                restoring = false
            }
            revealedCount = outlineDays.size
        }
        fun revealHistory(jump: Boolean) {
            if (jump) {
                jumpToHistory = true
                if (historyState.value.outlines.isNotEmpty()) return
            }
            historyState.value = historyState.value.reveal()
        }
        fun retryHistory(jump: Boolean) {
            historyProblem = null
            revealHistory(jump)
            historyRetry++
        }

        val selection = remember { OutlineSelection() }
        val handoff = remember { JournalInputHandoff() }
        val activity = rememberOutlineActivity(model.journalEdits, session)
        fun exitEditing() {
            focusManager.clearFocus()
            model.journalEdits.leaveLine(session)
            model.journalEdits.exit(session)
        }
        fun finishEditing() {
            exitEditing()
            selection.ids = emptySet()
        }
        var visibleRange by remember(list) { mutableStateOf(IntRange.EMPTY) }
        LaunchedEffect(list) {
            snapshotFlow {
                val visible = list.layoutInfo.visibleItemsInfo
                if (visible.isEmpty()) IntRange.EMPTY else visible.first().index..visible.last().index
            }.distinctUntilChanged().collect { visibleRange = it }
        }
        val sections = mutableListOf<OutlineSection>()
        var start = 0
        val visit = navigation
        val templateRevision = model.templateRevision.collectAsStateWithLifecycle().value
        val reservations by remember(model, session) {
            model.journal.state.map { state ->
                state?.takeIf { it.session == session && it.ready }?.reservedDays
            }.distinctUntilChanged()
        }.collectAsStateWithLifecycle(null)
        val inputs = model.templateInputs
        val pendingDays by inputs.pending.collectAsStateWithLifecycle()
        val dayEntries: List<WorkspaceOutline?> = listOf(null) + outlineDays
        for ((dayPosition, loadedDay) in dayEntries.withIndex()) {
            val day = loadedDay?.page?.journalDate ?: anchor
            val offset = start
            val section = key(day) {
                var retry by remember { mutableLongStateOf(0L) }
                var result by remember { mutableStateOf<GraphResult<WorkspaceOutline?>?>(loadedDay?.let { GraphResult.Ok(it) }) }
                val target = remember(session, graph, day) { TemplateDay(session, graph, day) }
                val pending = pendingDays[target]
                // A failed or off-screen response can still have committed. Refresh only
                // this day, retaining its review action even when real rows now exist.
                val review = pending?.takeIf { it.durable && !it.busy }?.intent?.request
                val stamp = Triple(refresh?.revision, recoveredDraftRevision, retry to review)
                var lastRead by remember { mutableStateOf(stamp.takeIf { loadedDay != null }) }
                val structure = refresh?.structure?.takeIf { it.outline.page.journalDate == day }
                var lastStructure by remember { mutableStateOf(structure) }
                LaunchedEffect(structure) {
                    // A newly appended day already has a current outline from the batch read.
                    if (structure != null && structure !== lastStructure) result = GraphResult.Ok(structure.outline)
                    lastStructure = structure
                }
                // Materialize a just-inserted target in the same composition as
                // the refresh instead of waiting for the result-copy effect.
                val outline = structure?.outline?.takeIf { structure !== lastStructure }
                    ?: (result as? GraphResult.Ok)?.value
                val blocks = outline?.blocks.orEmpty()
                val emptyDay = refresh?.ready == true && result is GraphResult.Ok && blocks.isEmpty()
                LaunchedEffect(target, retry) { inputs.inspect(target) }
                val page = outline?.page?.id
                val classify = emptyDay && lastRead == stamp
                var preview by remember(target, page, stamp, classify, templateRevision) {
                    mutableStateOf<org.graphdesk.ffi.MobileJournalTemplatePreview?>(null)
                }
                var lookupFailed by remember(target, page, stamp, classify, templateRevision) { mutableStateOf(false) }
                LaunchedEffect(target, page, stamp, classify, templateRevision) {
                    if (classify) {
                        preview = model.templatePreview(target, templateRevision)
                        lookupFailed = preview == null
                    }
                }
                val latestPreview by rememberUpdatedState(preview)
                val mode = preview?.let { templateMode(target, page, it, templateRevision) }
                val captureFree = reservations?.contains(day) == false
                val ordinary = captureFree && mode == TemplateMode.Ordinary && pending == TemplatePending()
                val binding = if (refresh?.ready == true && (blocks.isNotEmpty() || (emptyDay && ordinary)))
                    JournalOutlineEditor(model.journalEdits, session, day, page) else null
                fun adopt(intent: TemplateIntent, receipt: JournalStructureResult): Boolean {
                    val focus = model.journalEdits.state.value?.focus
                    if (focus != null && focus != receipt.focusId) return false
                    if (!model.journalEdits.adoptTemplate(session, intent, receipt)) return false
                    result = GraphResult.Ok(receipt.outline)
                    return true
                }
                // Format once per revealed day, outside lazy row composition during a fling.
                val localDate = remember(day) { LocalDate.parse(day) }
                val parts = remember(localDate, today, calendar, locale, todayLabel, yesterdayLabel, tomorrowLabel) {
                    JournalFormatDateParts(localDate, today, calendar, locale, todayLabel, yesterdayLabel, tomorrowLabel)
                }
                val season = remember(localDate, calendar) { calendar.journalSeason(localDate) }
                val tracked = remember(session, localDate, timeZone) { JournalTrackedTimeState() }
                val showTracked = settings.trackedTime && tracked.showSection
                var scheduled by remember(session, day, habitZone, today, habitRevision) {
                    mutableStateOf<GraphResult<MobileScheduledHabits>?>(null)
                }
                var habitRetry by remember(session, day) { mutableLongStateOf(0L) }
                LaunchedEffect(day, anchor, outline?.canUndo, outline?.canRedo, refresh?.ready) {
                    if (outline == null || refresh?.ready != true) return@LaunchedEffect
                    model.journalEdits.observeHistory(session, day, outline.canUndo, outline.canRedo)
                }
                val section = outlineSection(blocks, onOpenPage, binding, structure, model, list, day, offset, selection, activity, handoff,
                    graphId = graph,
                    journalHeading = true,
                    emptyDay = emptyDay,
                    filter = filter,
                    onOpenBlock = onOpenBlock,
                    aboveHeader = if (dayPosition == 0) ({
                        AnimatedVisibility(
                            visible = toolsRevealed,
                            enter = expandVertically(tween(WorkspaceDesign.revealMillis)),
                            exit = shrinkVertically(tween(WorkspaceDesign.revealMillis)),
                        ) {
                            // Subscribe only while revealed. Recheck the live session on click, including
                            // changes between the last frame and an accessibility action.
                            val workspace by model.state.collectAsStateWithLifecycle()
                            val edits by model.journalEdits.state.collectAsStateWithLifecycle()
                            val capture by model.journal.state.collectAsStateWithLifecycle()
                            val canStep = toolsRevealed && anchorReady && result is GraphResult.Ok &&
                                selection.ids.isEmpty() && !chooseDate && pendingDays.values.none { it.blocksSwitch || it.busy } &&
                                journalDayNavigationAllowed(session, workspace, edits, capture)
                            fun stepTo(targetDay: LocalDate) {
                                if (!canStep || !toolsRevealed || visit != navigation || chooseDate ||
                                    (selectedDate ?: today.toString()) != anchor || selection.ids.isNotEmpty() ||
                                    !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
                                    inputs.pending.value.values.any { it.blocksSwitch || it.busy } ||
                                    !journalDayNavigationAllowed(session, model.state.value, model.journalEdits.state.value,
                                        model.journal.state.value)) return
                                cancelTodayReturn()
                                finishEditing()
                                selectDay(targetDay)
                            }
                            JournalTools(
                                filter = filter,
                                settings = settings,
                                dayNavigationEnabled = canStep,
                                onPreviousDay = { stepTo(localDate.minusDays(1)) },
                                onNextDay = { stepTo(localDate.plusDays(1)) },
                                onCalendar = {
                                    finishEditing()
                                    chooseDate = true
                                    pickerDate = day
                                },
                                onFilter = {
                                    selection.ids = emptySet()
                                    filterMode = it.mode.name
                                    hideCompleted = it.hideCompleted
                                },
                                onSettings = {
                                    settings = it
                                    preferences.save(graph, it)
                                },
                                compact = compact,
                                onCompactChange = onCompactChange,
                                onDailyTemplate = onDailyTemplate?.let { open -> { finishEditing(); open() } },
                            )
                        }
                    }) else null,
                    belowHeading = {
                        if (showTracked) JournalTrackedTime(tracked, timeZone, locale)
                        if (settings.scheduledHabits) JournalScheduledHabits(scheduled, habitZone, locale, localDate, localDate == today,
                            onRetry = { habitRetry++ }, onOpenHabits = onOpenHabits)
                        if (day == anchor) {
                            JournalEditRecovery(session, model.journalEdits, onOpenPage)
                            JournalDraftRecovery(editor, model, locale, calendar)
                        }
                        if (result is GraphResult.Failed) WorkspaceLoadStatus(result, onRetry = { retry++ })
                        var attached by remember(target, templateRevision) { mutableStateOf(false) }
                        DisposableEffect(target, templateRevision) {
                            attached = true
                            onDispose { attached = false }
                        }
                        fun current() = attached && visit == navigation && !chooseDate &&
                            (selectedDate ?: today.toString()) == anchor && model.templateRevision.value == templateRevision &&
                            owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                            list.layoutInfo.visibleItemsInfo.any { it.key == "details:$day" &&
                                it.offset < list.layoutInfo.viewportEndOffset && it.offset + it.size > list.layoutInfo.viewportStartOffset }
                        val snapshot = preview
                        if (pending?.intent == null &&
                            (pending?.storageError == true || lookupFailed || mode == TemplateMode.Error)) {
                            TemplateLookupError { retry++ }
                        }
                        if (captureFree && mode == TemplateMode.Preview && snapshot != null && pending != null &&
                            (pending == TemplatePending() || pending.busy)) {
                            JournalTemplatePreview(snapshot, pending,
                                continueTyping = { typing, node, value ->
                                    current() && latestPreview === snapshot && inputs.continueTyping(target, typing, node, value)
                                },
                            ) { selected, node, value, typing, focused ->
                                inputs.accept(target, page, snapshot, templateRevision, selected, node, value,
                                    current = { current() && focused() && latestPreview === snapshot }, typing = typing, adopt = ::adopt)
                            }
                        }
                        if (pending?.intent != null) {
                            TemplateRecovery(pending,
                                retry = { intent ->
                                    val focus = model.journalEdits.state.value?.focus
                                    inputs.retry(target, intent, {
                                        current() && model.journalEdits.state.value?.focus == focus
                                    }, ::adopt)
                                },
                                discard = { if (current()) { inputs.discard(target, it); retry++ } })
                        }
                        if (settings.relatedPages && outline != null) {
                            RelatedPagesSection(
                                session = session,
                                pageId = outline.page.id,
                                model = model,
                                onOpenPage = onOpenPage,
                                onOpenBlock = onOpenBlock,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                    },
                    header = {
                        JournalDayHeading(
                            parts.second, localDate == today, hideCompleted, onChooseDate = {
                                finishEditing()
                                chooseDate = true
                                pickerDate = day
                            }, onToggleCompleted = {}, onToday = {},
                            primary = parts.first,
                            secondary = parts.second,
                            season = season,
                            dayKey = day,
                            anchorDay = dayPosition == 0,
                            onMenuSwipe = onMenuSwipe?.takeIf { selection.ids.isEmpty() },
                        )
                    },
                )
                val dayItems by rememberUpdatedState(offset until offset + section.size)
                LaunchedEffect(session, localDate, habitZone, today, habitRevision, habitRetry, anchorReady) {
                    if (habitRevision == null || !anchorReady) return@LaunchedEffect
                    owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        snapshotFlow {
                            val layout = list.layoutInfo
                            !list.isScrollInProgress && layout.visibleItemsInfo.any {
                                it.index in dayItems && it.size > 0 && it.offset < layout.viewportEndOffset &&
                                    it.offset + it.size > layout.viewportStartOffset
                            }
                        }.first { it }
                        withFrameNanos { }
                        val query = journalHabitDay(localDate, habitZone, Instant.now()) ?: return@repeatOnLifecycle
                        val loaded = model.habits.scheduled(session, query)
                        snapshotFlow { list.isScrollInProgress }.first { !it }
                        scheduled = loaded
                    }
                }
                LaunchedEffect(tracked, tracked.summaryAttempt, anchorReady, settings.trackedTime) {
                    // Let the Journal open first, then read each day once when visible and idle.
                    if (!settings.trackedTime || !anchorReady || tracked.summary != null) return@LaunchedEffect
                    snapshotFlow { !list.isScrollInProgress && visibleRange.any { it in dayItems } }.first { it }
                    withFrameNanos { }
                    tracked.summary = model.readTrackedDay(
                        session, localDate.timeReportBoundary(timeZone),
                        localDate.plusDays(1).timeReportBoundary(timeZone), details = false,
                    )
                }
                LaunchedEffect(tracked, tracked.detailsAttempt, settings.trackedTime) {
                    if (!settings.trackedTime || tracked.detailsAttempt == 0) return@LaunchedEffect
                    val result = model.readTrackedDay(
                        session, localDate.timeReportBoundary(timeZone),
                        localDate.plusDays(1).timeReportBoundary(timeZone), details = true,
                    )
                    tracked.details = result
                    if (result is GraphResult.Ok) tracked.summary = result
                }
                LaunchedEffect(stamp) {
                    if (result == null || lastRead != stamp) {
                        val refreshing = result is GraphResult.Ok
                        // Keep the laid-out rows stable while the reader is swiping through history.
                        if (refreshing) snapshotFlow {
                            !list.isScrollInProgress && visibleRange.any { it in dayItems }
                        }.first { it }
                        val loaded = model.workspaceJournal(session, day)
                        if (refreshing && list.isScrollInProgress) {
                            snapshotFlow { list.isScrollInProgress }.first { !it }
                        }
                        if (!model.activeTemplateDay(target)) return@LaunchedEffect
                        val previous = (result as? GraphResult.Ok)?.value
                        if (loaded is GraphResult.Ok || previous?.blocks.isNullOrEmpty()) result = loaded
                        lastRead = stamp
                        if (day == anchor) anchorReady = true
                    }
                }
                section
            }
            sections.add(section)
            start += section.size
        }
        // Optional history stays behind first paint and the first laid-out frame.
        LaunchedEffect(anchorReady, anchor, session, historyRetry) {
            if (!anchorReady) return@LaunchedEffect
            snapshotFlow { list.layoutInfo.visibleItemsInfo.isNotEmpty() && !list.isScrollInProgress }.first { it }
            withFrameNanos { }
            var lastCursor: String? = null
            while (true) {
                val current = historyState.value
                if (!current.needsPrefetch) {
                    snapshotFlow { historyState.value.needsPrefetch }.first { it }
                    continue
                }
                val cursor = current.before
                if (cursor == lastCursor) break
                lastCursor = cursor
                // Returning from the calendar can overlap the autosave of an earlier note.
                if (cursor == anchor) model.journalEdits.state.first { state ->
                    state?.session != session || state.working.none { id ->
                        state.edits[id]?.date?.let { it < anchor } == true
                    }
                }
                when (val loaded = model.workspaceJournalHistory(session, cursor)) {
                    is GraphResult.Ok -> historyState.value = historyState.value.receive(cursor, loaded.value)
                    is GraphResult.Failed -> {
                        historyProblem = loaded.problem
                        break
                    }
                }
            }
        }
        val hasOlderDays = outlineDays.isNotEmpty()
        LaunchedEffect(jumpToHistory, hasOlderDays, canRevealHistory) {
            if (jumpToHistory && hasOlderDays) {
                list.scrollToItem(sections.first().size)
                jumpToHistory = false
            } else if (!canRevealHistory) {
                jumpToHistory = false
            }
        }
        val earlierDays = stringResource(R.string.journal_previous_days)
        val historyAccess = if (canRevealHistory && historyProblem == null) Modifier.semantics {
            customActions = listOf(CustomAccessibilityAction(earlierDays) {
                revealHistory(jump = !hasOlderDays)
                true
            })
        } else Modifier
        val historyScroll = historyAccess.journalHistoryScroll(
            list,
            { historyState.value },
            onRetreat = { if (!jumpToHistory) historyState.value = historyState.value.retreat() },
            onLoad = { revealHistory(jump = false) },
            onHeaderReveal = { revealed -> toolsRevealed = revealed },
            headerVisible = { toolsRevealed },
            onUserScrollStart = { cancelTodayReturn() },
            restrictToDayEnd = !settings.continuous,
            snapToDays = !settings.continuous,
            daySpans = sections.map { JournalDaySpan(it.offset, it.size) },
            dayFits = { sections.map { it.fitsViewport() } },
        )
        val pastStart = dayEntries.indexOfFirst { (it?.page?.journalDate ?: anchor) < today.toString() }
            .takeIf { it >= 0 }?.let { sections[it].offset }
        OutlineList(list, sections, historyScroll, feedback = {
            JournalTaskFeedback(session, model.journalEdits)
            JournalQuickCapture(editor, model, today, list, pastStart,
                available = anchorReady && selection.ids.isEmpty() && activity.focus == null && activity.target == null,
                onToday = { returnToToday() },
                onView = { target ->
                    selectedDate = target.takeUnless { it == today }?.toString()
                    navigation++
                },
            )
        }, onBackgroundTap = { exitEditing() }, footer = {
            if (historyProblem != null || !canRevealHistory) {
                item("journal-history-controls:${outlineDays.lastOrNull()?.page?.journalDate ?: anchor}") {
                    val problem = historyProblem
                    if (problem != null) WorkspaceLoadStatus(GraphResult.Failed(problem), onRetry = { retryHistory(jump = false) })
                    else Text(stringResource(R.string.journal_history_end),
                        Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
        })
    }
    if (chooseDate) JournalDayPicker(pickerDate?.let(LocalDate::parse) ?: date, today,
        onSelect = ::selectDay, onDismiss = { chooseDate = false })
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
    var confirmDiscard by remember(draft?.id) { mutableStateOf(false) }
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
                    val attempted = journal?.attempts?.any { it.request == pending.id } == true
                    if (attempted) Text(stringResource(R.string.template_review))
                    if (pending.todo) {
                        Text(
                            stringResource(R.string.journal_todo),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Text(
                        pending.content, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                            .forUserContent(pending.content),
                    )
                    TextButton(
                        enabled = journal?.ready == true && journal.work == null &&
                            (attempted || pending.date !in journal.reservedDays),
                        onClick = { model.journal.resume(session, pending.id) },
                    ) {
                        Text(stringResource(
                            if (pending.conflict || attempted) R.string.journal_review_draft else R.string.journal_resume_draft, label,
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
                    label = stringResource(if (draft.todo) R.string.capture_todo_label else R.string.journal_capture),
                    placeholder = true,
                    enabled = journal.ready && journal.work != JournalSession.Work.Loading,
                    readOnly = draft.sealedForRetry || journal?.work == JournalSession.Work.Discarding,
                    onNext = { if (draft.canAdd) model.addJournalBlock(editor.key, draft.id) },
                )
                TextButton(
                    onClick = { model.addJournalBlock(editor.key, draft.id) },
                    enabled = journal.work == null && draft.canAdd,
                ) {
                    Text(stringResource(if (draft.sealedForRetry) R.string.retry_save else R.string.save))
                }
            }
        }
        val status = when {
            journal?.work == JournalSession.Work.Adding -> R.string.saving
            draft != null && journal.attempts.any { it.request == draft.id } -> R.string.template_review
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

// Rust returns creation seconds descending, then ID ascending. Keep that
// order for both browsing and title search, independently of block ranking.
internal class VisibleWorkspacePages(entries: List<WorkspacePageCatalogEntry>, includeJournal: Boolean) {
    private val byId = entries.asSequence()
        .filter { includeJournal || it.page.journalDate == null }
        .distinctBy { it.page.id }
        .associateBy { it.page.id }

    fun page(id: String): WorkspacePage? = byId[id]?.page

    fun titles(matches: (WorkspacePage) -> Boolean): List<WorkspacePageCatalogEntry> =
        byId.values.filter { matches(it.page) }

    fun blockHits(ranked: List<WorkspaceBlockHit>): List<WorkspaceBlockHit> =
        ranked.filter { it.pageId in byId }
}

private fun WorkspacePage.pagesTitle(calendar: WorkspaceCalendar, locale: java.util.Locale): String =
    if (journalDate != null) calendarTitle(calendar, locale) else title.replace("/", " / ")

@Composable
private fun NewPageDialog(draft: NewPageState, model: NoteViewModel) {
    val session = draft.session
    val enabled = !draft.saving && draft.createdId == null
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { if (enabled) model.dismissNewPage(session) },
        title = { Text(stringResource(R.string.pages_new)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft.title,
                    onValueChange = { model.editNewPage(session, it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.pages_title)) },
                    enabled = enabled,
                    isError = draft.problem != null,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
                        .forUserContent(draft.title),
                )
                draft.problem?.let { problem ->
                    val message = when (problem) {
                        GraphProblem.Invalid -> R.string.journal_page_invalid_title
                        GraphProblem.Conflict -> R.string.journal_page_duplicate_title
                        else -> R.string.journal_page_create_failed
                    }
                    Text(
                        stringResource(message),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { model.dismissNewPage(session) }, enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) }
        },
        confirmButton = {
            TextButton(onClick = { model.submitNewPage(session) }, enabled = enabled && draft.title.isNotBlank(),
                modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.pages_create)) }
        },
    )
}

@Composable
private fun PageCatalogRow(
    entry: WorkspacePageCatalogEntry,
    title: String,
    created: String?,
    onOpenPage: (String) -> Unit,
) {
    val palette = LocalJournalColors.current
    val journal = entry.page.journalDate != null
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpenPage(entry.page.id) }
            .heightIn(min = 48.dp).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(if (journal) R.drawable.workspace_calendar else R.drawable.workspace_pages),
            null, Modifier.size(22.dp), tint = palette.accent,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = palette.bodyText,
                style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content)
                    .forUserContent(title))
            if (journal) {
                Text(stringResource(R.string.journal), style = MaterialTheme.typography.labelMedium, color = palette.accent)
            }
            Text(
                if (created == null) stringResource(R.string.pages_created_unavailable)
                else stringResource(R.string.pages_created, created),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    HorizontalDivider(color = palette.divider)
}

@Composable
internal fun WorkspacePagesScreen(
    session: SessionId,
    model: NoteViewModel,
    onOpenPage: (String) -> Unit,
    onOpenBlock: (String, String) -> Unit = { page, _ -> onOpenPage(page) },
) {
    var query by rememberSaveable(session.value) { mutableStateOf("") }
    var retry by remember { mutableLongStateOf(0L) }
    var includeJournal by rememberSaveable(session.value) { mutableStateOf(false) }
    val draft by model.newPage.collectAsStateWithLifecycle()
    draft?.takeIf { it.session == session }?.let { current ->
        if (current.createdId == null) {
            NewPageDialog(current, model)
        } else {
            LaunchedEffect(session, current.createdId) {
                model.takeCreatedPage(session)?.let(onOpenPage)
            }
        }
    }

    val pagesRevision = model.pagesRevision.collectAsStateWithLifecycle().value
    var result by remember(session, pagesRevision) {
        mutableStateOf<GraphResult<List<WorkspacePageCatalogEntry>>?>(
            model.cachedPageCatalog(session)?.let { GraphResult.Ok(it) },
        )
    }
    LaunchedEffect(session, retry, pagesRevision) {
        val catalog = model.workspacePageCatalog(session, pagesRevision)
        if (model.isCurrentPageRead(session, pagesRevision)) result = catalog
    }
    val phrase = query.trim()
    val refresh by remember(model, session) { model.journalEdits.refreshes(session) }.collectAsStateWithLifecycle(null)
    var hits by remember(session, phrase, pagesRevision) {
        mutableStateOf<GraphResult<List<WorkspaceBlockHit>>?>(null)
    }
    LaunchedEffect(session, phrase, retry, refresh?.revision, pagesRevision) {
        if (phrase.isNotEmpty()) {
            delay(240)
            val ranked = model.workspaceBlockSearch(session, phrase)
            if (model.isCurrentPageRead(session, pagesRevision)) hits = ranked
        }
    }
    val visible = remember(result, includeJournal) {
        VisibleWorkspacePages((result as? GraphResult.Ok)?.value.orEmpty(), includeJournal)
    }
    val matches = remember(visible, hits) { visible.blockHits((hits as? GraphResult.Ok)?.value.orEmpty()) }
    val locale = LocalConfiguration.current.locales[0]
    val calendar = LocalWorkspaceCalendar.current
    val pages = remember(phrase, visible, calendar, locale) {
        visible.titles { phrase.isEmpty() || it.matchesCalendarPage(phrase, calendar, locale) }
    }
    var zone by remember { mutableStateOf(ZoneId.systemDefault()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { zone = ZoneId.systemDefault() }
    }
    val createdFormat = remember(calendar, locale, zone) { calendar.formatter("yMMMdjm", locale, zone) }
    val palette = LocalJournalColors.current
    val list = key(phrase, includeJournal) { rememberLazyListState() }
    val focus = LocalFocusManager.current
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val searching by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    BackHandler(enabled = draft == null && query.isNotEmpty() && !searching) { query = "" }
    Column(Modifier.fillMaxSize().padding(horizontal = WorkspaceDesign.gutter)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!searching) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { WorkspaceHeading(stringResource(R.string.workspace_pages)) }
                    TextButton(onClick = { model.startNewPage(session) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.pages_new), color = palette.accent)
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.workspace_search_all)) },
                shape = WorkspaceDesign.shape,
                trailingIcon = if (query.isEmpty()) null else ({
                    IconButton(onClick = { query = "" }) {
                        Icon(painterResource(R.drawable.journal_close), stringResource(R.string.workspace_search_clear))
                    }
                }),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { focus.clearFocus() }),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
                    .forUserContent(query),
            )
        }
        Row(
            Modifier.fillMaxWidth().toggleable(
                value = includeJournal, role = Role.Switch, onValueChange = { includeJournal = it },
            ).heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.pages_include_journals), Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium)
            Switch(checked = includeJournal, onCheckedChange = null)
        }
        if (result !is GraphResult.Ok) {
            if (result == null) {
                WorkspaceSkeleton(
                    Modifier.weight(1f).padding(top = 12.dp),
                    rows = 4, rowHeight = 56.dp, spacing = 6.dp,
                )
            } else {
                WorkspaceLoadStatus(result, onRetry = { retry++ })
            }
            return@Column
        }
        // Do not clamp a restored lazy position against a temporary one-row list.
        if (phrase.isNotEmpty() && hits == null && list.firstVisibleItemIndex > 0) {
            WorkspaceHint(stringResource(R.string.workspace_loading))
            return@Column
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(bottom = 12.dp)) {
            item("recovery") { JournalEditRecovery(session, model.journalEdits, onOpenPage) }
            if (phrase.isNotEmpty()) {
                if (hits !is GraphResult.Ok) item("search-status") { WorkspaceLoadStatus(hits, onRetry = { retry++ }) }
                if (matches.isNotEmpty()) item("blocks") {
                    SearchGroup(R.string.workspace_blocks, matches.size)
                }
                items(matches, key = { "hit:${it.blockId}" }) { hit ->
                    val page = visible.page(hit.pageId) ?: return@items
                    Column(Modifier.fillMaxWidth()
                        .clickable(role = Role.Button) { onOpenBlock(hit.pageId, hit.blockId) }
                        .heightIn(min = 48.dp).padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val title = page.pagesTitle(calendar, locale)
                        Text(title, style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Content)
                            .forUserContent(title), color = palette.accent)
                        if (page.journalDate != null) {
                            Text(stringResource(R.string.journal), style = MaterialTheme.typography.labelMedium, color = palette.accent)
                        }
                        Text(hit.preview, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                                .forUserContent(hit.preview))
                    }
                    HorizontalDivider(color = palette.divider)
                }
                if (pages.isNotEmpty()) item("titles") { SearchGroup(R.string.workspace_pages, pages.size) }
            }
            if (pages.isEmpty() && matches.isEmpty() && (phrase.isEmpty() || hits is GraphResult.Ok)) item("empty") {
                WorkspaceHint(stringResource(if (phrase.isEmpty()) R.string.pages_empty else R.string.workspace_no_matches))
                if (phrase.isNotEmpty()) WorkspaceHint(stringResource(R.string.workspace_search_hint))
            }
            items(pages, key = { "page:${it.page.id}" }) { entry ->
                val title = remember(entry.page, calendar, locale) { entry.page.pagesTitle(calendar, locale) }
                val created = remember(entry.createdAt, createdFormat) {
                    entry.createdAt?.let { seconds ->
                        runCatching { createdFormat.format(java.util.Date.from(Instant.ofEpochSecond(seconds))) }.getOrNull()
                    }
                }
                PageCatalogRow(entry, title, created, onOpenPage)
            }
        }
    }
}

@Composable
private fun SearchGroup(label: Int, count: Int) {
    Text(stringResource(R.string.workspace_result_count, stringResource(label), count),
        Modifier.padding(top = 8.dp, bottom = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun WorkspacePageScreen(
    session: SessionId,
    page: String,
    model: NoteViewModel,
    onOpenPage: (String) -> Unit,
    onBack: () -> Unit,
    onOpenBlock: (String, String) -> Unit = { target, _ -> onOpenPage(target) },
    pendingBlock: String? = null,
    onBlockConsumed: () -> Unit = {},
    graphId: String = "",
) {
    var retry by remember { mutableLongStateOf(0L) }
    var renaming by rememberSaveable(session.value, page) { mutableStateOf(false) }
    var result by remember(session, page) { mutableStateOf<GraphResult<WorkspaceOutline>?>(null) }
    val refresh by remember(model, session) { model.journalEdits.refreshes(session) }.collectAsStateWithLifecycle(null)
    val pagesRevision by remember(model) { model.pagesRevision }.collectAsStateWithLifecycle()
    val structure = refresh?.structure?.takeIf { it.outline.page.id == page }
    var lastStructure by remember(session, page) { mutableStateOf(structure) }
    val justChanged = structure?.outline?.takeIf { structure !== lastStructure }
    LaunchedEffect(structure) {
        if (justChanged != null) result = GraphResult.Ok(justChanged)
        lastStructure = structure
    }
    LaunchedEffect(session, page, refresh?.revision, pagesRevision, retry) {
        val loaded = model.workspacePage(session, page)
        if (loaded is GraphResult.Ok || result !is GraphResult.Ok) result = loaded
    }
    val outline = justChanged ?: (result as? GraphResult.Ok)?.value
    if (renaming && outline != null) {
        RenamePageDialog(
            session = session,
            page = outline.page,
            model = model,
            onDismiss = { renaming = false },
        )
    }
    LaunchedEffect(outline, pendingBlock) {
        if (outline != null && pendingBlock != null && outline.blocks.none { it.id == pendingBlock }) {
            onBlockConsumed()
        }
    }
    val historyDate = outline?.page?.editScope
    LaunchedEffect(session, page, historyDate, outline?.canUndo, outline?.canRedo, refresh?.ready) {
        if (outline == null || refresh?.ready != true) return@LaunchedEffect
        if (historyDate != null) {
            model.journalEdits.observeHistory(session, historyDate, outline.canUndo, outline.canRedo)
            model.journalEdits.setActiveHistoryDate(session, historyDate)
        } else {
            model.journalEdits.clearActiveHistory(session)
        }
    }
    DisposableEffect(session, page) {
        onDispose { model.journalEdits.clearActiveHistory(session) }
    }
    val blockEditor = historyDate?.takeIf { refresh?.ready == true }?.let { date ->
        JournalOutlineEditor(model.journalEdits, session, date, page)
    }
    if (outline == null) {
        Column(Modifier.padding(WorkspaceDesign.gutter)) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.workspace_back)) }
            WorkspaceLoadStatus(result, onRetry = { retry++ })
        }
        return
    }
    OutlineView(outline.blocks, onOpenPage, blockEditor, structure, model,
        graphId = graphId,
        highlightBlock = pendingBlock, onHighlightConsumed = onBlockConsumed, onOpenBlock = onOpenBlock, header = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text(stringResource(R.string.workspace_back)) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { renaming = true }) {
                    Text(stringResource(R.string.workspace_rename_page))
                }
            }
            WorkspaceHeading(outline.page.calendarTitle(LocalWorkspaceCalendar.current, LocalConfiguration.current.locales[0]))
            JournalEditRecovery(session, model.journalEdits, onOpenPage)
            if (outline.blocks.isEmpty() && blockEditor == null) Text(stringResource(R.string.workspace_empty_page))
            ChildPagesSection(
                session = session,
                pageId = outline.page.id,
                parentTitle = outline.page.title,
                model = model,
                onOpenPage = onOpenPage,
                modifier = Modifier.padding(vertical = 4.dp),
            )
            RelatedPagesSection(
                session = session,
                pageId = outline.page.id,
                model = model,
                onOpenPage = onOpenPage,
                onOpenBlock = onOpenBlock,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
    })
}

@Composable
private fun ChildPagesSection(
    session: SessionId,
    pageId: String,
    parentTitle: String,
    model: NoteViewModel,
    onOpenPage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pagesRevision by remember(model) { model.pagesRevision }.collectAsStateWithLifecycle()
    var retry by remember(session, pageId) { mutableLongStateOf(0L) }
    var result by remember(session, pageId) { mutableStateOf<GraphResult<List<WorkspacePage>>?>(null) }
    LaunchedEffect(session, pageId, pagesRevision, retry) {
        result = model.workspacePageDescendants(session, pageId)
    }
    val status = result
    if (status == null || (status is GraphResult.Ok && status.value.isEmpty())) return
    val palette = LocalJournalColors.current
    val calendar = LocalWorkspaceCalendar.current
    val locale = LocalConfiguration.current.locales[0]
    val parentDepth = remember(parentTitle) { normalizedPathSegments(parentTitle).size }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.workspace_child_pages),
            style = MaterialTheme.typography.labelMedium,
            color = palette.navIdleText,
        )
        when (status) {
            null -> Unit
            is GraphResult.Failed -> TextButton(onClick = { retry++ }) {
                Text(stringResource(R.string.retry_open))
            }
            is GraphResult.Ok -> {
                val pages = remember(status.value) { status.value.distinctBy { it.id } }
                for (page in pages) {
                    val depth = remember(page.title, parentDepth) {
                        (normalizedPathSegments(page.title).size - parentDepth).coerceAtLeast(1)
                    }
                    val label = remember(page, calendar, locale) { page.calendarTitle(calendar, locale) }
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpenPage(page.id) }
                            .heightIn(min = WorkspaceDesign.touch)
                            .padding(start = journalIndent(depth - 1, 16.dp, 6), top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            painterResource(if (page.journalDate != null) R.drawable.workspace_calendar else R.drawable.workspace_pages),
                            null, Modifier.size(16.dp), tint = palette.accent,
                        )
                        Text(
                            label,
                            Modifier.weight(1f),
                            style = journalBlockTextStyle().forUserContent(label),
                            color = palette.bodyText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RenamePageDialog(
    session: SessionId,
    page: WorkspacePage,
    model: NoteViewModel,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var title by rememberSaveable(session.value, page.id) { mutableStateOf(page.title) }
    var problem by remember(session, page.id) { mutableStateOf<Int?>(null) }
    var saving by remember(session, page.id) { mutableStateOf(false) }
    fun submit() {
        if (saving) return
        val canonical = canonicalPageTitle(title)
        if (canonical == null) {
            problem = R.string.workspace_rename_invalid
            return
        }
        problem = null
        saving = true
        scope.launch {
            try {
                when (val result = model.renameWorkspacePage(session, page.id, canonical)) {
                    is GraphResult.Ok -> onDismiss()
                    is GraphResult.Failed -> problem = when (result.problem) {
                        GraphProblem.Invalid -> R.string.workspace_rename_invalid
                        GraphProblem.Conflict -> R.string.workspace_rename_conflict
                        else -> R.string.workspace_rename_failed
                    }
                }
            } finally {
                saving = false
            }
        }
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.workspace_rename_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        problem = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.workspace_rename_page)) },
                    singleLine = true,
                    enabled = !saving,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content)
                        .forUserContent(title),
                )
                problem?.let {
                    Text(
                        stringResource(it),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) {
                Text(stringResource(R.string.cancel))
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }, enabled = !saving) {
                Text(stringResource(R.string.workspace_rename_confirm))
            }
        },
    )
}

// Linear nesting step matching the prototype. Placement, drop markers and touch routing
// must use the same logical offset; Compose mirrors the padding and offset in RTL.
internal fun journalIndent(depth: Int, step: Dp = 28.dp, maxDepth: Int = 9): Dp =
    step * depth.coerceIn(0, maxDepth)

private data class OutlineRow(
    val block: WorkspaceBlock, val depth: Int, val hasChildren: Boolean, val canMoveUp: Boolean, val canMoveDown: Boolean,
    val separatedRoot: Boolean,
)

private data class RetiringOutlineRow(
    val row: OutlineRow, val index: Int, val pin: PinnableContainer.PinnedHandle?,
    val byEnter: Boolean,
)

private class JournalReorderInteraction {
    var point by mutableStateOf<Offset?>(null)
    var drag by mutableStateOf<JournalDragPlan?>(null)
    var dragRows = emptyList<OutlineRow>()
    var drop by mutableStateOf<JournalTreeDrop?>(null)
    var grab by mutableStateOf(Offset.Zero)
    val dragging get() = drag != null
    var focusItem: PinnableContainer? = null
    var pin: PinnableContainer.PinnedHandle? = null
    var focusMovePending by mutableStateOf(false)

    fun releaseFocusPin() {
        pin?.release()
        pin = null
        focusMovePending = false
    }
}

private data class JournalIndentPreview(
    val roots: Set<String>,
    val originalParent: String?,
    val increase: Boolean,
    val committing: Boolean = false,
)

private data class PendingIndentAnchor(
    val rootId: String,
    val viewportY: Int,
    val previousParent: String?,
    val sourceBlocks: List<WorkspaceBlock>,
)

@Composable
internal fun JournalOutlineRowFrame(
    metrics: JournalMetrics,
    indent: Dp,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = journalBlockGeometry(metrics).minHeight)
            .then(modifier).padding(start = indent),
        verticalAlignment = Alignment.Top,
        content = content,
    )
}

@Composable
private fun OutlineView(
    blocks: List<WorkspaceBlock>,
    onOpenPage: (String) -> Unit,
    editor: JournalOutlineEditor?,
    structure: JournalStructureResult?,
    model: NoteViewModel,
    graphId: String = "",
    highlightBlock: String? = null,
    onHighlightConsumed: () -> Unit = {},
    onOpenBlock: (String, String) -> Unit = { page, _ -> onOpenPage(page) },
    header: @Composable () -> Unit,
) {
    val list = rememberLazyListState()
    val section = outlineSection(blocks, onOpenPage, editor, structure, model, list, "page", 0,
        remember(editor?.session, editor?.date) { OutlineSelection() },
        rememberOutlineActivity(model.journalEdits, editor?.session),
        remember(editor?.session, editor?.date) { JournalInputHandoff() }, header = header,
        graphId = graphId,
        onOpenBlock = onOpenBlock, highlightBlock = highlightBlock, onHighlightConsumed = onHighlightConsumed)
    val focusManager = LocalFocusManager.current
    OutlineList(list, listOf(section), feedback = { if (editor != null) JournalTaskFeedback(editor.session, editor.controller) },
        onBackgroundTap = editor?.let { active ->
            {
                focusManager.clearFocus()
                model.journalEdits.leaveLine(active.session, active.date)
                model.journalEdits.exit(active.session)
            }
        })
}

// One subscription per outline feed. Only live edits need a per-row text/error flow.
// Keeping text and cursor values out of this projection avoids invalidating the feed on keystrokes.
private data class OutlineActivity(
    val focus: String? = null,
    val target: String? = null,
    val problem: String? = null,
    val edits: Set<String> = emptySet(),
) {
    fun observes(id: String) = id == focus || id == target || id == problem || id in edits
}

@Composable
private fun rememberOutlineActivity(controller: JournalBlockEditor, session: SessionId?): OutlineActivity {
    if (session == null) return OutlineActivity()
    val changes = remember(controller, session) {
        controller.state.map { current ->
            if (current == null || current.session != session) OutlineActivity()
            else OutlineActivity(current.focus, current.structureTarget, current.structureProblem?.first, current.edits.keys)
        }.distinctUntilChanged()
    }
    return changes.collectAsStateWithLifecycle(OutlineActivity()).value
}

private class OutlineSelection {
    var section by mutableStateOf<String?>(null)
    var ids by mutableStateOf(emptySet<String>())
}

private class OutlineSection(
    val offset: Int,
    val size: Int,
    val fitsViewport: () -> Boolean,
    val gestureTarget: ((key: Any, x: Float, width: Int) -> JournalGestureTarget?)?,
    val rows: LazyListScope.(Int) -> Unit,
    val selectionBar: @Composable BoxScope.() -> Unit,
    val dragOverlay: @Composable BoxScope.() -> Unit,
    val keyboardTools: @Composable () -> Unit,
)

@Composable
private fun OutlineList(
    list: LazyListState, sections: List<OutlineSection>, modifier: Modifier = Modifier,
    toolbar: @Composable () -> Unit = {},
    feedback: @Composable () -> Unit = {},
    onBackgroundTap: (() -> Unit)? = null,
    footer: LazyListScope.() -> Unit = {},
) {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val keyboardOpen by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    Column(Modifier.fillMaxSize()) {
        if (!keyboardOpen) toolbar()
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // Tall days and day footers measure against the live viewport, so opening
            // or closing the IME never freezes the day boundary off-screen.
            val dayHeight = constraints.maxHeight
            val gestures = if (sections.any { it.gestureTarget != null }) Modifier.journalOutlineGestures { point ->
                if (list.isScrollInProgress) return@journalOutlineGestures null
                val layout = list.layoutInfo
                val y = point.y + layout.viewportStartOffset
                val item = layout.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size }
                    ?: return@journalOutlineGestures null
                sections.journalGestureSection(item.index, OutlineSection::offset)?.gestureTarget
                    ?.invoke(item.key, point.x, layout.viewportSize.width)
            } else Modifier
            LazyColumn(Modifier.fillMaxSize().then(modifier).then(gestures).then(
                if (onBackgroundTap != null) Modifier.journalBackgroundTap(onBackgroundTap) else Modifier,
            ), state = list,
                contentPadding = PaddingValues(
                    horizontal = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
                        .let { it.pagePadding - it.rowShift },
                    vertical = 0.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(0.dp)) {
                for (section in sections) section.rows(this, dayHeight)
                footer()
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                feedback()
                Box { for (section in sections) section.selectionBar(this) }
            }
            for (section in sections) section.dragOverlay(this)
        }
        if (keyboardOpen || LocalConfiguration.current.keyboard == Configuration.KEYBOARD_QWERTY) {
            for (section in sections) section.keyboardTools()
        }
    }
}

private data class OutlineHighlight(val id: String, val token: Long)

/** Local row placement when the new editor has not been measured yet. */
internal fun journalEnterRevealEdge(
    viewportTop: Int,
    viewportBottom: Int,
    caretTopPadding: Int,
    caretLineHeight: Int,
    forward: Boolean,
): Int = if (forward) {
    (viewportBottom - caretTopPadding - caretLineHeight).coerceAtLeast(viewportTop)
} else {
    viewportTop - caretTopPadding
}

internal fun journalEnterCaretDelta(caretTop: Int, lineHeight: Int, top: Int, bottom: Int): Int = when {
    caretTop < top -> caretTop - top
    caretTop + lineHeight > bottom -> minOf(caretTop + lineHeight - bottom, caretTop - top)
    else -> 0
}

/** Reading presentation only; the native editor continues to use the raw block text. */
internal fun journalReadingLinks(
    content: String,
    links: List<WorkspaceLink>,
    palette: JournalColors,
    done: Boolean,
    dateLabel: (String) -> String,
    onOpen: (String) -> Unit,
) = buildAnnotatedString {
    val decoration = if (done) {
        TextDecoration.Underline + TextDecoration.LineThrough
    } else {
        TextDecoration.Underline
    }
    val styles = TextLinkStyles(style = SpanStyle(
        color = palette.accent,
        fontWeight = FontWeight.Medium,
        textDecoration = decoration,
    ))
    var end = 0
    for (link in links) {
        val start = link.startUtf16.toInt()
        val next = link.endUtf16.toInt()
        if (start < end || next <= start || next > content.length) continue
        append(content.substring(end, start))
        end = next
        val label = link.journalDate?.let(dateLabel) ?: inlineLinkLabel(content.substring(start, end))
        val labelStart = length
        append(label)
        addLink(LinkAnnotation.Clickable(link.pageId, styles) { onOpen(link.pageId) }, labelStart, length)
    }
    append(content.substring(end))
}

@Composable
private fun outlineSection(
    blocks: List<WorkspaceBlock>, onOpenPage: (String) -> Unit, editor: JournalOutlineEditor?,
    structure: JournalStructureResult?, model: NoteViewModel, list: LazyListState, sectionId: String,
    offset: Int, selectionState: OutlineSelection, activity: OutlineActivity, handoff: JournalInputHandoff,
    journalHeading: Boolean = false,
    emptyDay: Boolean = false,
    filter: JournalFilter = JournalFilter(),
    aboveHeader: (@Composable () -> Unit)? = null,
    belowHeading: (@Composable () -> Unit)? = null,
    onOpenBlock: (String, String) -> Unit = { page, _ -> onOpenPage(page) },
    highlightBlock: String? = null,
    onHighlightConsumed: () -> Unit = {},
    header: @Composable () -> Unit,
    graphId: String = "",
): OutlineSection {
    val context = LocalContext.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val indentStep = metrics.step
    val maxIndent = metrics.maxIndent
    val geometry = journalBlockGeometry(metrics)
    fun outlineIndent(depth: Int) = journalIndent(depth, indentStep, maxIndent)
    LaunchedEffect(editor?.session, editor?.pageId, blocks) {
        if (editor?.pageId != null) editor.controller.observeOutline(editor.session, editor.pageId, blocks)
    }
    DisposableEffect(editor?.session, editor?.date) {
        onDispose { if (editor != null) editor.controller.leaveLine(editor.session, editor.date) }
    }
    val pendingIds: Set<String> = if (editor == null) emptySet() else {
        remember(editor.controller, editor.session, editor.date) {
            editor.controller.pendingBlockIds(editor.session, editor.date)
        }.collectAsStateWithLifecycle(emptySet()).value
    }
    val sectionBlocks = remember(blocks, pendingIds) {
        val pending = pendingIds.filterTo(linkedSetOf()) { id -> blocks.none { it.id == id } }
        if (pending.isEmpty()) blocks
        else blocks + pending.map { WorkspaceBlock(it, null, "", 0, emptyList(), null, null, null) }
    }
    val readyBlock = remember(sectionBlocks) {
        sectionBlocks.lastOrNull { it.parentId == null }
            ?.takeIf { it.content.isEmpty() && it.taskStatus == null && sectionBlocks.none { block -> block.parentId == it.id } }
    }
    val expansionContext = context.applicationContext
    val expansion = remember(expansionContext) { WorkspaceExpansionPreferences(expansionContext) }
    val sectionBlockIds = remember(blocks) { blocks.mapTo(linkedSetOf()) { it.id } }
    var collapsed by remember(expansion, graphId, sectionId, sectionBlockIds) {
        mutableStateOf(expansion.collapsed(graphId, sectionBlockIds))
    }
    fun collapseBlocks(next: Set<String>) {
        val added = next - collapsed
        val removed = collapsed - next
        if (added.isEmpty() && removed.isEmpty()) return
        collapsed = next
        for (id in added) expansion.setCollapsed(graphId, id, true)
        for (id in removed) expansion.setCollapsed(graphId, id, false)
    }
    LaunchedEffect(blocks, expansion, graphId) {
        val stored = expansion.collapsed(graphId, sectionBlockIds)
        if (!collapsed.containsAll(stored)) collapseBlocks(collapsed + stored)
    }
    val selectedIds = if (selectionState.section == sectionId) selectionState.ids else emptySet()
    fun select(ids: Set<String>) {
        selectionState.section = sectionId
        selectionState.ids = ids
    }
    var menuId by remember(editor?.session, editor?.date) { mutableStateOf<String?>(null) }
    val reorder = remember(editor?.session, editor?.date) { JournalReorderInteraction() }
    var keepFocusedAt by remember(reorder) { mutableStateOf<JournalStructureResult?>(null) }
    DisposableEffect(reorder) { onDispose { reorder.releaseFocusPin() } }
    var indentPreview by remember(editor?.session, editor?.date) { mutableStateOf<JournalIndentPreview?>(null) }
    var pendingIndentAnchor by remember(editor?.session, editor?.date) { mutableStateOf<PendingIndentAnchor?>(null) }
    var swipeHint by remember(editor?.session, editor?.date) { mutableStateOf<Pair<String, JournalSwipe>?>(null) }
    var pagePanelFor by remember(editor?.session, editor?.date) { mutableStateOf<String?>(null) }
    var suppressFocusExit by remember(editor?.session, editor?.date) { mutableStateOf(false) }
    var refocusTick by remember(editor?.session, editor?.date) { mutableIntStateOf(0) }
    var previousStructureTarget by remember(editor?.session, editor?.date) { mutableStateOf<String?>(null) }
    LaunchedEffect(activity.target) {
        val target = activity.target
        if (previousStructureTarget != null && target == null) suppressFocusExit = false
        previousStructureTarget = target
    }
    val hasSelection = selectedIds.isNotEmpty()
    BackHandler(enabled = hasSelection) { select(emptySet()) }
    val byId = remember(sectionBlocks) { sectionBlocks.associateBy { it.id } }
    var pendingTransfer by remember(editor?.session, editor?.date) { mutableStateOf<RetiringOutlineRow?>(null) }
    fun releaseTransfer() {
        pendingTransfer?.pin?.release()
        pendingTransfer = null
    }
    DisposableEffect(editor?.session, editor?.date) { onDispose { releaseTransfer() } }
    // Keep a presentation-only copy under the same lazy key until native focus
    // leaves. Logical focus and the canonical outline can update independently.
    val transfer = pendingTransfer
    val retiring = transfer?.takeIf { handoff.owner == it.row.block.id && activity.focus != null }
    LaunchedEffect(transfer, retiring, activity.target, activity.focus, activity.problem) {
        if (transfer != null && pendingTransfer === transfer && (
            retiring == null ||
                (activity.target == null && activity.focus == transfer.row.block.id &&
                    activity.problem == transfer.row.block.id)
            )) releaseTransfer()
    }
    val focused = activity.focus?.takeIf(byId::containsKey)
    val ancestors = remember(byId, focused, selectedIds, highlightBlock) {
        (selectedIds + listOfNotNull(focused, highlightBlock)).flatMap { id ->
            generateSequence(byId[id]?.parentId) { byId[it]?.parentId }.toList()
        }.toSet()
    }
    LaunchedEffect(ancestors) {
        if (collapsed.any { it in ancestors }) collapseBlocks(collapsed - ancestors)
    }
    LaunchedEffect(focused) {
        if (pagePanelFor != null && pagePanelFor != focused) {
            pagePanelFor = null
            suppressFocusExit = false
        }
    }
    LaunchedEffect(editor?.pageId, structure) {
        if (structure != null && structure.outline.page.id == editor?.pageId && collapsed.isNotEmpty()) {
            val byId = structure.outline.blocks.associateBy { it.id }
            val parents = generateSequence(byId[structure.focusId]?.parentId) { byId[it]?.parentId }.toSet()
            if (collapsed.any(parents::contains)) collapseBlocks(collapsed - parents)
        }
    }
    val projection = remember(sectionBlocks, filter, focused, activity.target, handoff.owner, pendingIds) {
        journalProject(sectionBlocks, filter, setOfNotNull(focused, activity.target, handoff.owner) + pendingIds)
    }
    val shownBlocks = projection.blocks
    LaunchedEffect(projection, selectedIds, menuId) {
        if (filter.active) {
            fun actionable(id: String) = id !in projection.context && shownBlocks.any { it.id == id }
            if (menuId?.let { !actionable(it) } == true) menuId = null
            val visibleSelection = selectedIds.filterTo(mutableSetOf(), ::actionable)
            if (selectionState.section == sectionId && visibleSelection != selectedIds) select(visibleSelection)
        }
    }
    val rows = remember(sectionBlocks, shownBlocks, collapsed, ancestors) {
        val siblings = sectionBlocks.groupBy { it.parentId }
        val indexes = siblings.values.flatMap { group -> group.mapIndexed { index, block -> block.id to (index to group.lastIndex) } }.toMap()
        val shownSiblings = if (shownBlocks === sectionBlocks) siblings else shownBlocks.groupBy { it.parentId }
        val stack = ArrayDeque<Pair<WorkspaceBlock, Int>>()
        shownSiblings[null].orEmpty().asReversed().forEach { stack.addLast(it to 0) }
        var rootCount = 0
        buildList {
            while (stack.isNotEmpty()) {
                val (block, depth) = stack.removeLast()
                val children = shownSiblings[block.id].orEmpty()
                val (index, lastIndex) = indexes.getValue(block.id)
                val separatedRoot = depth == 0 && rootCount++ > 0
                add(OutlineRow(block, depth, children.isNotEmpty(), index > 0, index < lastIndex, separatedRoot))
                if (block.id !in collapsed || block.id in ancestors) children.asReversed().forEach { stack.addLast(it to depth + 1) }
            }
        }
    }
    val prefixSize = 1 + (if (aboveHeader != null) 1 else 0) + (if (belowHeading != null) 1 else 0)
    val rowIndex = remember(rows) { rows.mapIndexed { index, row -> row.block.id to index }.toMap() }
    val retiredRow = retiring?.takeIf { it.row.block.id !in rowIndex }
    val retiredIndex = retiredRow?.index?.coerceAtMost(rows.size)
    val displayRows = remember(rows, retiredRow) {
        if (retiredRow == null || retiredIndex == null) rows
        else rows.toMutableList().apply { add(retiredIndex, retiredRow.row) }
    }
    fun displayIndex(index: Int) = if (retiredIndex != null && index >= retiredIndex) index + 1 else index
    fun pinTransfer(row: OutlineRow, index: Int, container: PinnableContainer?, byEnter: Boolean = false) {
        if (handoff.owner != row.block.id) return
        releaseTransfer()
        pendingTransfer = RetiringOutlineRow(row, rowIndex[row.block.id] ?: index, container?.pin(), byEnter)
    }
    val focusedIndex = focused?.let(rowIndex::get)
    val focusItemIndex by rememberUpdatedState(focusedIndex?.let { offset + displayIndex(it) + prefixSize })
    val focusRow = focusedIndex?.let(rows::get)
    val caretTopPadding by rememberUpdatedState(with(LocalDensity.current) {
        val rootSpacing = if (focusRow?.separatedRoot == true) metrics.rootGap + metrics.rootPadTop + 1.dp else 0.dp
        val firstRowSpacing = if ((journalHeading || belowHeading == null) && focusedIndex != null &&
            displayIndex(focusedIndex) == 0) metrics.listTopPadding else 0.dp
        (geometry.verticalPadding + rootSpacing + firstRowSpacing).roundToPx()
    })
    val blockLineHeight = journalBlockTextStyle().lineHeight
    val caretLineHeight = with(LocalDensity.current) { blockLineHeight.roundToPx() }
    suspend fun revealFocused(id: String, index: Int, entered: Boolean = false) {
        val layout = list.layoutInfo
        val visible = layout.visibleItemsInfo
        val headerBottom = if (journalHeading) visible.firstOrNull { it.key == "heading:$sectionId" }
            ?.let { it.offset + it.size } else null
        val top = maxOf(layout.viewportStartOffset, headerBottom ?: layout.viewportStartOffset)
        val current = visible.firstOrNull { it.key == id }
        if (entered) {
            if (current == null) {
                // Place an uncomposed Enter target at the near edge, with only
                // enough room for its first caret line. Do not top-align a row
                // just below the IME-resized viewport.
                val forward = index >= list.firstVisibleItemIndex
                val edge = journalEnterRevealEdge(top, layout.viewportEndOffset, caretTopPadding, caretLineHeight, forward)
                list.scrollToItem(index, -edge)
            } else {
                // Enter starts at the new row's first line. The pinned date is
                // not a clipping parent observed by the field, so include it in
                // the viewport check. Leave subsequent caret/IME moves native.
                val delta = journalEnterCaretDelta(current.offset + caretTopPadding, caretLineHeight,
                    top, layout.viewportEndOffset)
                if (delta != 0) list.scrollBy(delta.toFloat())
            }
        } else if (current == null || current.offset + current.size <= top) {
            list.scrollToItem(index, -top)
        }
    }
    LaunchedEffect(focused, focusRow != null) {
        val id = focused ?: return@LaunchedEffect
        if (focusRow == null) return@LaunchedEffect
        val entered = transfer?.byEnter == true && transfer.row.block.id != id
        // Let the new keyed outline measure before deciding it is off-screen.
        // Treating an old index as identity here used to align an already visible
        // row to the top during the native focus handoff.
        if (entered) withFrameNanos { }
        val index = focusItemIndex ?: return@LaunchedEffect
        revealFocused(id, index, entered)
    }
    var highlightedBlock by remember(sectionId) { mutableStateOf<OutlineHighlight?>(null) }
    var highlightToken by remember(sectionId) { mutableLongStateOf(0L) }
    LaunchedEffect(highlightBlock, sectionBlocks) {
        val target = highlightBlock ?: return@LaunchedEffect
        if (target !in rowIndex) return@LaunchedEffect
        highlightToken += 1
        highlightedBlock = OutlineHighlight(target, highlightToken)
        rowIndex[target]?.let { list.scrollToItem(offset + displayIndex(it) + prefixSize) }
        onHighlightConsumed()
    }
    // Consuming the navigation request cancels the effect above, not the highlight timer.
    LaunchedEffect(highlightedBlock) {
        val shown = highlightedBlock ?: return@LaunchedEffect
        delay(1600)
        if (highlightedBlock?.token == shown.token) highlightedBlock = null
    }
    val palette = LocalJournalColors.current
    val linkCalendar = LocalWorkspaceCalendar.current
    val linkLocale = LocalConfiguration.current.locales[0]
    val linkDates = remember(linkCalendar, linkLocale) {
        lazy(LazyThreadSafetyMode.NONE) { linkCalendar.formatter("yMMMd", linkLocale, java.time.ZoneOffset.UTC) }
    }
    val guides = palette.rowRail
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val selection = remember(sectionBlocks, selectedIds) {
        if (hasSelection) journalIndentSelection(sectionBlocks, selectedIds) else JournalIndentSelection(emptyList(), false, false)
    }
    val structureBusy = activity.target != null

    val preview = indentPreview?.takeIf { candidate ->
        byId[candidate.roots.first()]?.let { it.parentId == candidate.originalParent } == true
    }
    LaunchedEffect(preview, indentPreview?.committing) {
        if (preview == null && indentPreview?.committing == true) indentPreview = null
    }
    // Keep inter-group spacing outside the row. The lazy-item offset includes
    // that chrome; anchor the row itself when a root becomes a child or vice versa.
    val listTop = metrics.listTopPadding
    val rootInset = if (journalHeading) metrics.rowShift else 0.dp
    val rowEdge = metrics.pagePadding - metrics.rowShift + rootInset
    fun rowTopInset(index: Int) = with(density) {
        (if ((journalHeading || belowHeading == null) && index == 0) listTop.roundToPx() else 0) +
            (if (rows[index].separatedRoot) metrics.rootGap.roundToPx() +
                DividerDefaults.Thickness.roundToPx() + metrics.rootPadTop.roundToPx() else 0)
    }

    fun validIndent(ids: Set<String>, increase: Boolean): JournalIndentSelection? {
        if (editor == null || structureBusy) return null
        val move = if (ids == selectedIds) selection else journalIndentSelection(sectionBlocks, ids)
        return move.takeIf { if (increase) it.canIndent else it.canOutdent }
    }

    fun changeIndentWithAnchor(roots: List<String>, increase: Boolean, onFinished: (Boolean) -> Unit = {}) {
        val active = editor ?: return
        val root = roots.firstOrNull()
        val layout = list.layoutInfo
        val visible = root?.let { id -> layout.visibleItemsInfo.firstOrNull { it.key == id } }
        val row = root?.let(rowIndex::get)
        val anchor = if (root != null && visible != null && row != null) {
            PendingIndentAnchor(root, visible.offset - layout.viewportStartOffset + rowTopInset(row), byId[root]?.parentId, sectionBlocks)
        } else null
        pendingIndentAnchor = anchor
        active.controller.changeIndent(active.session, active.date, roots, increase) { saved ->
            if (!saved && pendingIndentAnchor == anchor) pendingIndentAnchor = null
            onFinished(saved)
        }
    }

    fun applyIndent(ids: Set<String>, increase: Boolean) {
        if (editor == null) return
        val move = validIndent(ids, increase) ?: return
        changeIndentWithAnchor(move.roots, increase)
    }

    LaunchedEffect(pendingIndentAnchor, sectionBlocks) {
        val anchor = pendingIndentAnchor ?: return@LaunchedEffect
        val changed = byId[anchor.rootId]
        if (changed == null || changed.parentId == anchor.previousParent) {
            // A failed save clears the anchor in its callback. A successful result that
            // did not reparent the root must not stay armed and capture a later edit.
            if (sectionBlocks !== anchor.sourceBlocks) pendingIndentAnchor = null
            return@LaunchedEffect
        }
        val index = rowIndex[anchor.rootId] ?: run {
            pendingIndentAnchor = null
            return@LaunchedEffect
        }
        val desiredOffset = anchor.viewportY - rowTopInset(index)
        if (!list.isScrollInProgress) {
            // Apply during the next measure instead of drawing the committed
            // tree first, then issuing a second programmatic scroll.
            list.requestScrollToItem(offset + index + prefixSize, -desiredOffset)
        }
        pendingIndentAnchor = null
    }

    fun holdBody(id: String) {
        if (editor == null || structureBusy) return
        menuId = null
        focusManager.clearFocus()
        editor.controller.exit(editor.session)
        if (id !in selectedIds) select(setOf(id))
    }

    fun dropAt(point: Offset): JournalTreeDrop? {
        val drag = reorder.drag ?: return null
        if (structureBusy || selectionState.section != sectionId || !selectionState.ids.containsAll(drag.rootIds)) return null
        val origin = reorder.dragRows
        if (origin !== rows) {
            if (origin.size != rows.size || rows.indices.any {
                origin[it].block.id != rows[it].block.id || origin[it].block.parentId != rows[it].block.parentId
            }) return null
            reorder.dragRows = rows
        }
        val layout = list.layoutInfo
        val width = layout.viewportSize.width.toFloat()
        val height = layout.viewportSize.height.toFloat()
        val margin = with(density) { rowEdge.toPx() }
        if (point.x < margin || point.x >= width - margin || point.y < 0f || point.y >= height) return null
        val position = point.y + layout.viewportStartOffset
        val item = layout.visibleItemsInfo.firstOrNull {
            position >= it.offset && position < it.offset + it.size
        } ?: return null
        val id = item.key as? String ?: return null
        return drag.drop(id, journalDropPlacement((position - item.offset) / item.size))
    }

    fun applyReorder(move: JournalSiblingMove, keepFocus: Boolean = false) {
        if (editor == null || structureBusy) return
        if (keepFocus) {
            if (reorder.focusMovePending) return
            reorder.focusMovePending = true
            reorder.pin = reorder.focusItem?.pin()
        }
        editor.controller.reorderSiblings(editor.session, editor.date, move.ids, move.before) { saved ->
            if (keepFocus) {
                keepFocusedAt = editor.controller.state.value?.structureResult.takeIf { saved }
                if (keepFocusedAt == null) reorder.releaseFocusPin()
            }
        }
    }

    LaunchedEffect(keepFocusedAt, sectionBlocks, focused) {
        val moved = keepFocusedAt ?: return@LaunchedEffect
        if (focused != moved.focusId) {
            keepFocusedAt = null
            reorder.releaseFocusPin()
            return@LaunchedEffect
        }
        if (sectionBlocks.map { it.id } != moved.outline.blocks.map { it.id }) return@LaunchedEffect
        // Keep the text field mounted through the LazyColumn's new placement.
        withFrameNanos { }
        withFrameNanos { }
        focusItemIndex?.let { revealFocused(moved.focusId, it) }
        keepFocusedAt = null
        reorder.releaseFocusPin()
    }

    val currentDropAt by rememberUpdatedState<(Offset) -> JournalTreeDrop?>(::dropAt)
    LaunchedEffect(reorder.dragging) {
        if (!reorder.dragging) return@LaunchedEffect
        val edge = with(density) { 54.dp.toPx() }
        val step = with(density) { 10.dp.toPx() }
        val margin = with(density) { rowEdge.toPx() }
        fun proximityAt(point: Offset): Float {
            val viewport = list.layoutInfo.viewportSize
            if (point.x < margin || point.x >= viewport.width - margin || point.y !in 0f..viewport.height.toFloat()) return 0f
            return when {
                point.y < edge -> (point.y - edge) / edge
                point.y > viewport.height - edge -> (point.y - viewport.height + edge) / edge
                else -> 0f
            }
        }
        snapshotFlow {
            val point = reorder.point
            if (!reorder.dragging || point == null) 0f else proximityAt(point)
        }.distinctUntilChanged().collectLatest { initial ->
            if (initial == 0f) return@collectLatest
            while (reorder.dragging) {
                withFrameNanos { }
                val point = reorder.point ?: break
                val proximity = proximityAt(point)
                if (proximity == 0f || list.scrollBy(step * proximity) == 0f) break
                reorder.drop = currentDropAt(point)
            }
        }
    }

    fun canAssignTask(id: String): Boolean =
        editor != null && !structureBusy && !hasSelection && byId[id] != null

    val actions = rememberUpdatedState(if (editor == null) null else JournalGestureActions(
        onPressed = {},
        onBodyHold = ::holdBody,
        onDotHold = { menuId = it },
        onHorizontal = { id, swipe ->
            if (indentPreview?.committing != true) {
                val increase = swipe?.increasesIndent(rtl)
                val ids = if (id in selectedIds) selectedIds else setOf(id)
                val move = if (swipe?.stage == JournalSwipeStage.Indent) increase?.let { validIndent(ids, it) } else null
                swipeHint = swipe?.let { id to it }
                indentPreview = if (increase != null && move != null) {
                    JournalIndentPreview(move.roots.toSet(), byId[move.roots.first()]?.parentId, increase)
                } else null
            }
        },
        swipeActionable = { id, swipe ->
            journalSwipeActionable(
                swipe = swipe,
                rtl = rtl,
                canMoveIndent = { increase ->
                    if (indentPreview?.committing == true) false
                    else validIndent(if (id in selectedIds) selectedIds else setOf(id), increase) != null
                },
                canAssignTask = canAssignTask(id),
                currentTask = byId[id]?.taskStatus,
            )
        },
        onHorizontalEnd = taskRelease@{ id, swipe ->
            swipeHint = null
            val task = swipe?.taskState(rtl)
            if (task != null) {
                if (indentPreview?.committing != true) indentPreview = null
                if (swipe?.stage == JournalSwipeStage.TaskArmed && canAssignTask(id)) {
                    editor.controller.swipeTask(editor.session, editor.date, byId.getValue(id), task)
                }
                return@taskRelease
            }
            val pending = indentPreview?.takeUnless { it.committing }
            if (pending != null && swipe?.stage == JournalSwipeStage.Indent) {
                indentPreview = pending.copy(committing = true)
                changeIndentWithAnchor(pending.roots.toList(), pending.increase) { saved ->
                    if (!saved) indentPreview = null
                }
            } else if (indentPreview?.committing != true) {
                indentPreview = null
            }
        },
        onDrag = drag@{ id, point ->
            if (!reorder.dragging) {
                val ids = selectionState.ids.takeIf { selectionState.section == sectionId } ?: return@drag
                if (structureBusy || filter.active || id !in ids) return@drag
                val plan = JournalDragPlan(rows.map { it.block }, ids)
                if (plan.rootIds.isEmpty()) return@drag
                reorder.dragRows = rows
                reorder.drag = plan
                val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }
                val depth = rowIndex[id]?.let { rows.getOrNull(it)?.depth } ?: 0
                val contentLeft = with(density) { rowEdge.toPx() }
                val indent = with(density) { outlineIndent(depth).toPx() }
                val top = item?.offset?.toFloat() ?: point.y
                val previewWidth = with(density) { 196.dp.toPx() }
                reorder.grab = Offset(
                    x = (point.x - (contentLeft + indent)).coerceIn(0f, previewWidth * 0.4f),
                    y = (point.y - top).coerceIn(0f, with(density) { 120.dp.toPx() }),
                )
            }
            reorder.point = point
            reorder.drop = dropAt(point)
        },
        onDragEnd = { point ->
            val drag = reorder.drag
            val final = point?.let(::dropAt)
            if (drag != null && final != null && final == reorder.drop) {
                editor.controller.moveSubtrees(editor.session, editor.date, drag.rootIds, final)
            }
            reorder.point = null
            reorder.drop = null
            reorder.dragRows = emptyList()
            reorder.drag = null
            reorder.grab = Offset.Zero
        },
    ))
    fun gestureTarget(key: Any, pointerX: Float, width: Int): JournalGestureTarget? {
        val id = key as? String ?: return null
        if (id in projection.context) return null
        val row = rowIndex[id]?.let(rows::get) ?: return null
        val x = if (rtl) width - pointerX else pointerX
        val contentLeft = with(density) { rowEdge.toPx() }
        val handle = contentLeft + with(density) { outlineIndent(row.depth).toPx() }
        val handleEnd = handle + with(density) { geometry.leadingWidth.toPx() }
        // The task glyph shares the fixed leading gutter with the bullet, so task
        // status never changes the start of the text/gesture region.
        val contentEnd = width - with(density) {
            (metrics.pagePadding + if (row.hasChildren) metrics.disclosureWidth else 0.dp).toPx()
        }
        val editable = journalBlockIsEditable(id, focused, handoff.owner)
        val region = journalGestureRegion(x, contentLeft, handle, handleEnd, contentEnd, editable) ?: return null
        return JournalGestureTarget(id, dot = region == JournalGestureRegion.Dot, actions)
    }

    val showReadyLine = editor != null && (readyBlock == null || shownBlocks.none { it.id == readyBlock.id }) && !hasSelection
    val dayFits = remember(sectionId) { mutableStateOf<Boolean?>(null) }
    val measuredHeights = remember(sectionId) { mutableStateMapOf<String, Int>() }
    val spacing = 0
    val minimumRow = with(density) { geometry.minHeight.roundToPx() }
    val minimumRowsHeight = displayRows.size.toLong() * minimumRow
    val windowHeight = if (journalHeading) LocalWindowInfo.current.containerSize.height else 0
    // A translated or enlarged action bar may wrap. Keep its last measured height
    // while the drag preview temporarily replaces it so rows don't shift mid-drop.
    var selectionHeight by remember(density) { mutableIntStateOf(with(density) { 60.dp.roundToPx() }) }
    val itemCount = prefixSize + displayRows.size + (if (showReadyLine) 1 else 0) + (if (hasSelection) 1 else 0)
    return OutlineSection(
        offset = offset,
        size = itemCount + if (journalHeading) 1 else 0,
        fitsViewport = { dayFits.value == true },
        gestureTarget = if (editor == null) null else ::gestureTarget,
        rows = { viewport ->
            // Keep recording while the IME is up. A wrapped row may scroll out of
            // composition before the viewport grows and the footer needs its height.
            val trackHeights = journalHeading && minimumRowsHeight < maxOf(windowHeight, viewport)
            val measure = journalHeading && minimumRowsHeight < viewport
            fun measured(key: String): Modifier = if (trackHeights) Modifier.onSizeChanged {
                if (measuredHeights[key] != it.height) measuredHeights[key] = it.height
            } else Modifier
            if (aboveHeader != null) {
                item("journal-tools:$sectionId", contentType = "tools") {
                    Column(Modifier.heightIn(min = 1.dp).then(measured("tools"))) { aboveHeader() }
                }
            }
            if (journalHeading) stickyHeader("heading:$sectionId", contentType = "heading") {
                SideEffect { if (!measure) dayFits.value = false }
                Box(measured("heading")) { header() }
            } else item("heading:$sectionId", contentType = "heading") { header() }
            if (belowHeading != null) item("details:$sectionId", contentType = "details") {
                Column(
                    measured("details").testTag("day-details:$sectionId").padding(
                        start = metrics.rowShift, end = metrics.rowShift, top = if (journalHeading) 0.dp else listTop,
                    ),
                ) { belowHeading() }
            }
            itemsIndexed(displayRows, key = { _, row -> row.block.id }, contentType = { _, _ -> "outline-row" }) { index, row ->
                val block = row.block
                val editor = editor?.takeUnless { block.id in projection.context }
                val isCollapsed = block.id in collapsed
                val isSelected = block.id in selectedIds
                // Commit width once. Animating this padding rewrapped text on
                // intermediate frames and put the rails ahead of the gutter.
                val visualDepth = row.depth.coerceAtMost(maxIndent)
                val lifting = reorder.dragging && isSelected
                val rowShape = if (row.separatedRoot) RoundedCornerShape(0.dp)
                    else RoundedCornerShape(if (isSelected) 10.dp else 9.dp)
                val background = when {
                    isSelected -> Modifier.background(palette.buttonActiveFill, rowShape)
                    block.id == highlightedBlock?.id -> Modifier.border(1.dp, palette.accent, rowShape)
                    else -> Modifier
                }
                Column(
                    measured(block.id).fillMaxWidth().padding(
                        top = if ((journalHeading || belowHeading == null) && index == 0) listTop else 0.dp,
                        start = rootInset,
                        end = metrics.rowShift,
                    ),
                ) {
                    if (row.separatedRoot) {
                        Spacer(Modifier.height(metrics.rootGap))
                        HorizontalDivider(color = if (journalHeading) palette.divider.copy(alpha = 0.55f) else palette.divider)
                        Spacer(Modifier.height(metrics.rootPadTop))
                    }
                    Box(Modifier.fillMaxWidth()) {
                        JournalOutlineRowFrame(
                            metrics, outlineIndent(visualDepth),
                            background
                                .then(if (lifting) Modifier.alpha(0.55f) else Modifier)
                                .drawBehind {
                                    fun x(distance: Float) = if (rtl) size.width - distance else distance
                                    val stroke = 1.dp.toPx()
                                    for (level in 0 until visualDepth) {
                                        val rail = x((20.dp + indentStep * level).toPx())
                                        val distant = journalHeading && level < visualDepth - 1
                                        drawLine(guides, Offset(rail, 0f), Offset(rail, size.height), stroke,
                                            alpha = if (distant) 0.45f else 1f)
                                    }
                                }
                                .semantics { if (isSelected) selected = true },
                        ) {
                            val state = if (editor != null && activity.observes(block.id)) {
                                val rowFlow = remember(editor.controller, editor.session, block.id) {
                                    editor.controller.rowState(editor.session, block.id)
                                }
                                rowFlow.collectAsStateWithLifecycle(null).value
                            } else null
                            val edit = state?.edit
                            val isReadyLine = editor != null && readyBlock?.id == block.id
                            val taskStatus = block.taskStatus
                            val entryHeading = journalHeading && when (block.presentation?.heading) {
                                "h1", "h2", "h3" -> true
                                else -> false
                            }
                            val journalGlyph: (@Composable () -> Unit)? = if (journalHeading) ({
                                JournalEntryGlyph(
                                    taskStatus, block.taskPriority, entryHeading, isCollapsed,
                                    active = isSelected || block.id == focused,
                                )
                            }) else null
                            fun toggle() {
                                select(if (isSelected) selectedIds - block.id else selectedIds + block.id)
                            }
                            if (editor == null || retiredRow?.row?.block?.id == block.id) {
                                Box(
                                    Modifier.width(geometry.leadingWidth).heightIn(min = metrics.checkHeight),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (journalGlyph != null) journalGlyph()
                                    else if (taskStatus != null) JournalTaskGlyph(taskStatus)
                                    else JournalBulletDot(
                                        root = row.depth == 0,
                                        hasChildren = row.hasChildren,
                                        folded = isCollapsed,
                                    )
                                }
                            } else {
                                JournalBlockMenu(
                                    editor, row, state, menuId == block.id, { menuId = if (it) block.id else null },
                                    selected = isSelected,
                                    editing = block.id == focused,
                                    folded = isCollapsed,
                                    journalGlyph = journalGlyph,
                                    onSelect = {
                                        focusManager.clearFocus()
                                        editor.controller.exit(editor.session)
                                        toggle()
                                        menuId = null
                                    },
                                    onToggleTask = {
                                        if (hasSelection) toggle()
                                        else if (!structureBusy) {
                                            val next = if (taskStatus == "done") JournalTaskState.TODO
                                            else JournalTaskState.DONE
                                            editor.controller.setTaskState(editor.session, editor.date, block, next)
                                        }
                                    },
                                    onIndent = { applyIndent(setOf(block.id), it) },
                                    canChangeStructure = !structureBusy && edit?.newBlock != true,
                                    onMove = { applyReorder(it, keepFocus = block.id == focused) },
                                    moveOptions = {
                                        val order = JournalSiblingOrder(sectionBlocks, setOf(block.id))
                                        JournalMove.entries.associateWith(order::move)
                                    },
                                )
                            }
                            val editing = block.id == focused && state?.focused == true && edit != null
                            val fieldEdit = when {
                                editing -> edit
                                activity.focus != null && handoff.owner == block.id -> edit ?: handoff.outgoing(block.id)
                                else -> null
                            }
                            if (editor != null && fieldEdit != null) {
                                SideEffect { handoff.update(block.id, fieldEdit) }
                                val container = LocalPinnableContainer.current
                                if (editing) {
                                    DisposableEffect(reorder, container) {
                                        reorder.focusItem = container
                                        onDispose { if (reorder.focusItem === container) reorder.focusItem = null }
                                    }
                                }
                                // The sole empty TODO is converted back to a plain empty
                                // bullet in place, so it must not enter the transferring-row
                                // pin/suppress state used when a sibling is deleted.
                                val inPlaceRemoval = block.taskStatus == "todo" &&
                                    sectionBlocks.none { it.parentId == block.id } && sectionBlocks.size == 1
                                EditingJournalBlock(
                                    editor, block.id, fieldEdit, state,
                                    active = editing,
                                    handoff = handoff,
                                    readyLine = isReadyLine,
                                    completed = block.taskStatus == "done",
                                    modifier = Modifier.weight(1f),
                                    priority = block.taskPriority,
                                    presentation = block.presentation,
                                    done = block.taskStatus == "done",
                                    canRemoveEmpty = fieldEdit.value.text.isEmpty() &&
                                        block.taskPriority == null && block.presentation == null && block.links.isEmpty() &&
                                        sectionBlocks.none { it.parentId == block.id } &&
                                        (block.taskStatus == "todo" ||
                                            (block.taskStatus == null && sectionBlocks.size > 1)),
                                    transferOutgoing = retiring?.row?.block?.id == block.id,
                                    suppressFocusExit = suppressFocusExit && focused == block.id,
                                    suppressRefocus = pagePanelFor == block.id,
                                    refocusTrigger = if (focused == block.id) refocusTick else 0,
                                    onBeforeFocusTransfer = {
                                        suppressFocusExit = true
                                        pinTransfer(row, index, container, byEnter = true)
                                    },
                                    onRemoveStarted = {
                                        if (!inPlaceRemoval && handoff.owner == block.id) {
                                            suppressFocusExit = true
                                            pinTransfer(row, index, container)
                                        }
                                    },
                                    onRemoveFailed = {
                                        if (pendingTransfer?.row?.block?.id == block.id) {
                                            suppressFocusExit = false
                                            releaseTransfer()
                                        }
                                    },
                                    onFocused = { if (focused == block.id) suppressFocusExit = false },
                                )
                            } else {
                                val editLabel = stringResource(if (hasSelection) R.string.journal_select_block else R.string.journal_edit_block)
                                val selectLabel = stringResource(R.string.journal_select_block)
                                val blockModifier = if (editor == null) Modifier
                                    else Modifier
                                        .semantics {
                                            onLongClick(selectLabel) {
                                                holdBody(block.id)
                                                true
                                            }
                                        }
                                        .clickable(interactionSource = null, indication = null, onClickLabel = editLabel) {
                                            if (hasSelection) toggle()
                                            else {
                                                if (selectionState.ids.isNotEmpty()) select(emptySet())
                                                editor.controller.begin(
                                                    editor.session, editor.pageId.orEmpty(), editor.date, block,
                                                )
                                            }
                                        }
                                val entrySemantics = if (entryHeading) Modifier.semantics { heading() } else Modifier
                                Column(Modifier.weight(1f).then(entrySemantics).then(blockModifier),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    val content = edit?.value?.text ?: block.content
                                    val pagePrompt = !journalHeading && isReadyLine && content.isEmpty()
                                    val linked = if (!pagePrompt && block.links.isNotEmpty() && content == block.content) {
                                        journalReadingLinks(content, block.links, palette, block.taskStatus == "done",
                                            dateLabel = { linkDates.value.formatCivilDay(LocalDate.parse(it)) },
                                            onOpen = { if (hasSelection) toggle() else onOpenPage(it) },
                                        )
                                    } else null
                                    JournalReadingText(
                                        if (pagePrompt) stringResource(R.string.journal_capture) else content, metrics,
                                        done = block.taskStatus == "done", muted = pagePrompt || block.id in projection.context,
                                        selected = isSelected, annotated = linked, presentation = block.presentation,
                                    )
                                    block.taskPriority?.let { priority ->
                                        JournalPriority(priority)
                                    }
                                    if (edit != null && (edit.saveProblem != null || edit.recoveryProblem != null)) JournalEditProblem(edit)
                                    else if (state?.problem != null) {
                                        Text(stringResource(R.string.journal_structure_failed), color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                            if (row.hasChildren) {
                                val description = stringResource(if (isCollapsed) R.string.workspace_expand_block else R.string.workspace_collapse_block)
                                Box(
                                    Modifier.size(metrics.disclosureWidth).clickable(
                                        enabled = !hasSelection,
                                        onClickLabel = description,
                                    ) {
                                        if (!isCollapsed && block.id in ancestors && editor != null) editor.controller.exit(editor.session)
                                        collapseBlocks(if (isCollapsed) collapsed - block.id else collapsed + block.id)
                                    }.semantics { contentDescription = description },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painterResource(R.drawable.journal_down), null,
                                        Modifier.size(18.dp).rotate(if (!isCollapsed) 0f else if (rtl) 90f else -90f),
                                        tint = if (isSelected) palette.accent else palette.navIdleText,
                                    )
                                }
                            }
                        }
                        val hint = swipeHint?.takeIf { it.first == block.id }?.second
                        val task = hint?.taskState(rtl)
                        if (hint != null && task == null) {
                            val increase = hint.increasesIndent(rtl)
                            val ids = if (isSelected) selectedIds else setOf(block.id)
                            Box(Modifier.align(Alignment.TopEnd)
                                .size(metrics.disclosureWidth).background(palette.actionBarBackground, MaterialTheme.shapes.small),
                                contentAlignment = Alignment.Center) {
                                JournalSwipeIndicator(hint, increase, validIndent(ids, increase) != null)
                            }
                        }
                        if (task != null && hint != null) {
                            val effective = task.swipedStatus(block.taskStatus)
                            if (effective != block.taskStatus && canAssignTask(block.id)) {
                                val badge = when (effective) {
                                    "todo" -> JournalTaskState.TODO
                                    "done" -> JournalTaskState.DONE
                                    else -> null
                                }
                                JournalTaskSwipeBadge(
                                    badge, hint?.stage == JournalSwipeStage.TaskArmed,
                                    Modifier.align(if (hint.right != rtl) Alignment.CenterStart else Alignment.CenterEnd).padding(4.dp),
                                    current = block.taskStatus,
                                )
                            }
                        }
                    }
                }
            }
            if (showReadyLine) {
                item("journal-ready-line:$sectionId", contentType = "journal-ready-line") {
                    Box(
                        measured("ready").testTag("journal-ready-line:$sectionId").padding(
                            top = if ((journalHeading || belowHeading == null) && rows.isEmpty()) listTop else 0.dp,
                            start = metrics.rowShift, end = metrics.rowShift,
                        ),
                    ) {
                        val firstBlock = journalHeading && emptyDay
                        JournalReadyLine(editor!!, showLabel = !journalHeading || firstBlock, firstBlock = firstBlock)
                    }
                }
            }
            if (hasSelection) item("journal-selection-space:$sectionId", contentType = "selection-space") {
                Spacer(Modifier.layout { _, constraints ->
                    layout(constraints.minWidth, selectionHeight) {}
                })
            }
            if (journalHeading) item("day-end:$sectionId", contentType = "day-end") {
                val content = if (measure) {
                    (if (aboveHeader != null) measuredHeights["tools"] ?: 0 else 0) +
                        (measuredHeights["heading"] ?: 0) +
                        (if (belowHeading != null) measuredHeights["details"] ?: 0 else 0) +
                        (if (showReadyLine) measuredHeights["ready"] ?: minimumRow else 0) +
                        (if (hasSelection) selectionHeight else 0) +
                        displayRows.sumOf { measuredHeights[it.block.id] ?: minimumRow }
                } else viewport
                val fits = measure && content <= viewport
                SideEffect { dayFits.value = fits }
                val footerHeight = with(density) {
                    journalDayRemainder(viewport, content, itemCount, spacing)
                        .coerceAtLeast(32.dp.roundToPx())
                }
                Spacer(
                    Modifier.fillMaxWidth().testTag("day-end:$sectionId")
                        .height(with(density) { footerHeight.toDp() }),
                )
            }
        },
        selectionBar = {
            if (hasSelection && !reorder.dragging) {
                JournalSelectionBar(
                    selectedIds.size, !structureBusy && selection.canIndent, !structureBusy && selection.canOutdent,
                    onIndent = { applyIndent(selectedIds, it) },
                    moves = remember(sectionBlocks, selectedIds, structureBusy) {
                        val selectedOrder = JournalSiblingOrder(sectionBlocks, selectedIds)
                        JournalMove.entries.associateWith { if (structureBusy) null else selectedOrder.move(it) }
                    },
                    onMove = { applyReorder(it) },
                    onCopy = {
                        val liveEdits = editor?.controller?.state?.value?.edits
                        val rowsToCopy = displayRows.map { row ->
                            val id = row.block.id
                            JournalCopyRow(
                                id = id,
                                depth = row.depth,
                                text = liveEdits?.get(id)?.value?.text ?: row.block.content,
                            )
                        }
                        val text = journalCopyText(rowsToCopy, selectedIds)
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(
                            ClipData.newPlainText(context.getString(R.string.journal_copy), text),
                        )
                    },
                    onClear = { select(emptySet()) },
                    modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { selectionHeight = it.height }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        },
        dragOverlay = {
            val drag = reorder.drag
            if (drag != null) JournalDragOverlay(
                roots = drag.roots,
                pointer = { reorder.point },
                grab = { reorder.grab },
                drop = reorder.drop,
                list = list,
                rtl = rtl,
                indentation = { depth -> rowEdge + outlineIndent(depth) },
                modifier = Modifier.matchParentSize(),
            )
        },
        keyboardTools = {
            // Keep the toolbar composition stable across Enter/Backspace block
            // handoffs. Its configuration popup, scroll offset and enabled states
            // should update in place rather than being remounted per block ID.
            val activeBlock = activity.focus?.let { id ->
                byId[id]
                    ?: structure?.outline?.blocks?.firstOrNull { it.id == id }
                    ?: editor?.let { active ->
                        active.controller.state.value
                            ?.takeIf { it.session == active.session }
                            ?.structureResult
                            ?.takeIf { it.outline.page.journalDate == active.date }
                            ?.outline?.blocks?.firstOrNull { it.id == id }
                    }
            }
            if (editor != null && activeBlock != null) {
                val move = remember(sectionBlocks, activeBlock.id) { journalIndentSelection(sectionBlocks, setOf(activeBlock.id)) }
                val composing by remember(editor.controller, editor.session, activeBlock.id) {
                    editor.controller.rowState(editor.session, activeBlock.id)
                        .map { it?.edit?.value?.composition != null }.distinctUntilChanged()
                }.collectAsStateWithLifecycle(false)
                val moves = remember(sectionBlocks, activeBlock.id) {
                    val order = JournalSiblingOrder(sectionBlocks, setOf(activeBlock.id))
                    JournalMove.entries.associateWith(order::move)
                }
                JournalKeyboardTools(
                    editor = editor,
                    block = activeBlock,
                    model = model,
                    enabled = !structureBusy,
                    canIndent = move.canIndent,
                    canOutdent = move.canOutdent,
                    onIndent = { applyIndent(setOf(activeBlock.id), it) },
                    moves = if (composing || reorder.focusMovePending) emptyMap() else moves,
                    onMove = { applyReorder(it, keepFocus = true) },
                    choosingPage = pagePanelFor == activeBlock.id,
                    onChoosingPageChange = { open ->
                        if (open) {
                            pagePanelFor = activeBlock.id
                            suppressFocusExit = true
                        } else {
                            pagePanelFor = null
                            refocusTick++
                        }
                    },
                    selected = activeBlock.id in selectedIds,
                    selecting = hasSelection,
                    onToggleSelect = {
                        val id = activeBlock.id
                        if (id in selectedIds) select(selectedIds - id) else select(selectedIds + id)
                    },
                )
            }
        },
    )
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
    Box(Modifier.size(32.dp).then(fill), contentAlignment = Alignment.Center) {
        Icon(
            painterResource(if (increase) R.drawable.journal_indent else R.drawable.journal_outdent),
            null, Modifier.size(19.dp), tint,
        )
    }
}

@Composable
private fun JournalSelectionBar(
    count: Int,
    canIndent: Boolean,
    canOutdent: Boolean,
    onIndent: (Boolean) -> Unit,
    moves: Map<JournalMove, JournalSiblingMove?>,
    onMove: (JournalSiblingMove) -> Unit,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier,
) {
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val padding = metrics.actionBarPadding
    var choosingMove by remember { mutableStateOf(false) }
    Surface(
        modifier.widthIn(max = 736.dp).fillMaxWidth(),
        shape = RoundedCornerShape(metrics.actionBarRadius),
        color = palette.actionBarBackground,
        contentColor = palette.bodyText,
        tonalElevation = 0.dp,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, palette.actionBarBorder),
    ) {
        FlowRow(
            Modifier.padding(horizontal = padding, vertical = padding),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.journal_selected_count, count),
                Modifier.padding(start = 8.dp, end = 4.dp),
                style = journalButtonTextStyle(palette.bodyText),
                color = palette.bodyText,
            )
            val direct = LocalConfiguration.current.screenWidthDp >= 360 &&
                LocalDensity.current.fontScale <= 1.15f
            val dragHint = count > 1 && moves.values.none { it != null } && !canIndent && !canOutdent
            if (dragHint) {
                Text(stringResource(R.string.journal_drag_hint), Modifier.weight(1f).padding(horizontal = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = palette.navIdleText)
            }
            if (direct) {
                if (canOutdent || canIndent) {
                    JournalToolButton(
                        onClick = { onIndent(false) },
                        icon = R.drawable.journal_outdent,
                        contentDescription = stringResource(R.string.journal_outdent),
                        enabled = canOutdent,
                        height = 44.dp,
                        minWidth = metrics.actionButtonMinWidth,
                        horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                        color = palette.actionBarText,
                    )
                    JournalToolButton(
                        onClick = { onIndent(true) },
                        icon = R.drawable.journal_indent,
                        contentDescription = stringResource(R.string.journal_indent),
                        enabled = canIndent,
                        height = 44.dp,
                        minWidth = metrics.actionButtonMinWidth,
                        horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                        color = palette.actionBarText,
                    )
                }
                for (direction in JournalMove.entries) {
                    val move = moves[direction]
                    JournalToolButton(
                        onClick = { if (move != null) onMove(move) },
                        icon = direction.icon,
                        contentDescription = stringResource(direction.label),
                        enabled = move != null,
                        height = 44.dp,
                        minWidth = metrics.actionButtonMinWidth,
                        horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                        color = palette.actionBarText,
                    )
                }
            } else Box {
                JournalToolButton(
                    onClick = { choosingMove = true },
                    label = stringResource(R.string.journal_move),
                    enabled = moves.values.any { it != null } || canIndent || canOutdent,
                    height = 44.dp,
                    minWidth = metrics.actionButtonMinWidth,
                    horizontalPadding = if (metrics.mobile) 8.dp else 10.dp,
                    color = palette.actionBarText,
                )
                DropdownMenu(expanded = choosingMove, onDismissRequest = { choosingMove = false }) {
                    JournalMoveMenuItems(moves) {
                        choosingMove = false
                        onMove(it)
                    }
                    JournalBlockMenuItem(stringResource(R.string.journal_indent), canIndent) {
                        choosingMove = false
                        onIndent(true)
                    }
                    JournalBlockMenuItem(stringResource(R.string.journal_outdent), canOutdent) {
                        choosingMove = false
                        onIndent(false)
                    }
                }
            }
            JournalToolButton(
                onClick = onCopy,
                icon = R.drawable.journal_copy,
                contentDescription = stringResource(R.string.journal_copy),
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
private fun JournalReadyLine(editor: JournalOutlineEditor, showLabel: Boolean, firstBlock: Boolean = false) {
    val line by remember(editor.controller, editor.session, editor.date) {
        editor.controller.lineState(editor.session, editor.date)
    }.collectAsStateWithLifecycle(null)
    val palette = LocalJournalColors.current
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val label = stringResource(R.string.journal_capture)
    val color = palette.accent
    if (firstBlock) {
        // An empty day presents a normal empty bullet instead of a persistent
        // add button. Nothing is persisted until the user types; tapping the
        // bullet opens the deferred in-memory first block immediately.
        val geometry = journalBlockGeometry(metrics)
        Column {
            JournalOutlineRowFrame(
                metrics,
                0.dp,
                modifier = Modifier.fillMaxWidth()
                    .testTag("journal-write-area:${editor.date}")
                    .semantics { contentDescription = label }
                    .clickable(role = Role.Button) {
                        editor.controller.startFirstBlock(editor.session, editor.date)
                    },
            ) {
                Box(
                    Modifier.width(geometry.leadingWidth).heightIn(min = metrics.checkHeight)
                        .testTag("journal-empty-day-bullet:${editor.date}"),
                    contentAlignment = Alignment.Center,
                ) {
                    JournalEntryGlyph(status = null, priority = null, heading = false, folded = false)
                }
                JournalReadingText("", metrics, done = false, modifier = Modifier.weight(1f))
            }
            if (line?.problem != null) {
                Text(stringResource(R.string.journal_start_failed), color = MaterialTheme.colorScheme.error)
            }
        }
        return
    }
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = WorkspaceDesign.touch)
                .testTag("journal-write-area:${editor.date}").semantics { contentDescription = label }
                .clickable(enabled = line == null || line?.problem != null, role = Role.Button) {
                    editor.controller.startLine(editor.session, editor.date)
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (showLabel) {
                Box(Modifier.width(metrics.dotWidth), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.journal_plus), null, Modifier.size(20.dp), tint = color)
                }
                Text(label, color = color, style = journalButtonTextStyle(color), fontWeight = FontWeight.Medium)
            }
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
    folded: Boolean,
    journalGlyph: (@Composable () -> Unit)?,
    onSelect: () -> Unit,
    onToggleTask: () -> Unit,
    onIndent: (Boolean) -> Unit,
    canChangeStructure: Boolean,
    onMove: (JournalSiblingMove) -> Unit,
    moveOptions: () -> Map<JournalMove, JournalSiblingMove?>,
) {
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    var choosingPriority by remember(expanded) { mutableStateOf(false) }
    var choosingMove by remember(expanded) { mutableStateOf(false) }
    val label = stringResource(R.string.journal_block_actions)
    val taskAction = row.block.taskStatus?.let {
        stringResource(if (it == "done") R.string.journal_task_mark_todo else R.string.journal_task_mark_done)
    }
    val taskDescription = when (row.block.taskStatus) {
        "todo" -> stringResource(R.string.journal_task_todo)
        "done" -> stringResource(R.string.journal_task_done)
        else -> null
    }
    val gutterAction = if (taskAction != null) taskAction else label
    Box {
        Box(
            Modifier.width(journalBlockGeometry(metrics).leadingWidth).heightIn(min = metrics.checkHeight)
                .clickable(role = Role.Button) {
                    if (taskAction != null) onToggleTask() else onExpanded(true)
                }
                .semantics {
                    contentDescription = gutterAction
                    if (taskDescription != null) stateDescription = taskDescription
                    onLongClick(label) {
                        onExpanded(true)
                        true
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val taskStatus = row.block.taskStatus
            if (journalGlyph != null) journalGlyph()
            else if (taskStatus != null) JournalTaskGlyph(taskStatus)
            else JournalBulletDot(
                root = row.depth == 0,
                hasChildren = row.hasChildren,
                folded = folded,
                selected = selected || editing,
            )
        }
        // Avoid constructing a popup and its transition for every block entering the viewport.
        if (expanded) DropdownMenu(expanded = true, onDismissRequest = { onExpanded(false) }) {
            val selectLabel = stringResource(if (selected) R.string.journal_deselect_block else R.string.journal_select_block)
            val indentLabel = stringResource(R.string.journal_indent)
            val outdentLabel = stringResource(R.string.journal_outdent)
            val insertLabel = stringResource(R.string.journal_insert_after)
            val canChange = canChangeStructure && state?.structuring != true && state?.edit?.let {
                it.newBlock || it.saveProblem != null || it.recoveryProblem != null || it.discarding
            } != true
            val perform: (JournalBlockAction) -> Unit = {
                onExpanded(false)
                editor.controller.changeStructure(editor.session, row.block.id, it, editor.date)
            }
            if (choosingPriority) {
                for (priority in listOf(null) + JournalTaskPriority.entries) {
                    val active = row.block.taskPriority == priority
                    DropdownMenuItem(
                        text = { Text(stringResource(priority?.label ?: R.string.journal_task_priority_none)) },
                        modifier = Modifier.semantics { this.selected = active },
                        leadingIcon = if (active) ({ Text("✓") }) else null,
                        enabled = canChange,
                        onClick = {
                            onExpanded(false)
                            editor.controller.setTaskPriority(editor.session, editor.date, row.block.id, priority)
                        },
                    )
                }
                return@DropdownMenu
            }
            if (choosingMove) {
                JournalMoveMenuItems(if (canChange) moveOptions() else emptyMap()) {
                    onExpanded(false)
                    onMove(it)
                }
                return@DropdownMenu
            }
            for (task in listOf(JournalTaskState.DONE, JournalTaskState.TODO)) {
                if (row.block.taskStatus == task.storageStatus) continue
                val action = if (task == JournalTaskState.DONE) R.string.journal_task_mark_done else R.string.journal_task_mark_todo
                JournalBlockMenuItem(stringResource(action), canChange) {
                    onExpanded(false)
                    editor.controller.setTaskState(editor.session, editor.date, row.block, task)
                }
            }
            if (row.block.taskStatus != null) {
                JournalBlockMenuItem(stringResource(R.string.journal_task_priority), canChange) { choosingPriority = true }
            }
            HorizontalDivider()
            JournalBlockMenuItem(selectLabel, canChange, onSelect)
            JournalBlockMenuItem(stringResource(R.string.journal_move), canChange && (row.canMoveUp || row.canMoveDown)) {
                choosingMove = true
            }
            JournalBlockMenuItem(indentLabel, canChange && row.canMoveUp) {
                onExpanded(false)
                onIndent(true)
            }
            JournalBlockMenuItem(outdentLabel, canChange && row.block.parentId != null) {
                onExpanded(false)
                onIndent(false)
            }
            HorizontalDivider()
            JournalBlockMenuItem(insertLabel, canChange) { perform(JournalBlockAction.INSERT_AFTER) }
        }
    }
}

@Composable
private fun JournalMoveMenuItems(moves: Map<JournalMove, JournalSiblingMove?>, onMove: (JournalSiblingMove) -> Unit) {
    for (direction in JournalMove.entries) {
        val move = moves[direction]
        JournalBlockMenuItem(stringResource(direction.label), move != null) { move?.let(onMove) }
    }
}

@Composable
private fun JournalBlockMenuItem(label: String, enabled: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, enabled = enabled, onClick = onClick)
}

@Composable
private fun WorkspaceLoadStatus(result: GraphResult<*>?, onRetry: () -> Unit) {
    if (result == null) Status(stringResource(R.string.workspace_loading))
    else if (result is GraphResult.Failed) {
        Status(stringResource(R.string.workspace_load_failed), error = true)
        TextButton(onClick = onRetry) { Text(stringResource(R.string.retry_open)) }
    }
}

@Composable
internal fun WorkspaceHeading(label: String) {
    Text(label, style = MaterialTheme.typography.headlineMedium.copy(textDirection = TextDirection.Content)
        .forUserContent(label),
        modifier = Modifier.semantics { heading() })
}

@Composable
internal fun WorkspaceHint(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(vertical = 6.dp), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
