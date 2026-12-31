package org.graphdesk.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

import kotlinx.coroutines.launch
import org.graphdesk.ffi.MobileBlockPresentation
import org.graphdesk.ffi.MobileDailyTemplateConfig
import org.graphdesk.ffi.MobileDailyTemplateNode
import java.time.LocalDate

internal fun templateOrder(nodes: List<MobileDailyTemplateNode>): List<MobileDailyTemplateNode> =
    buildList {
        fun visit(parent: UInt?) {
            nodes.filter { it.parent == parent }.forEach { add(it); visit(it.id) }
        }
        visit(null)
    }

private fun templateSubtree(nodes: List<MobileDailyTemplateNode>, root: UInt): Set<UInt> =
    buildSet {
        fun visit(id: UInt) { add(id); nodes.filter { it.parent == id }.forEach { visit(it.id) } }
        visit(root)
    }

internal fun templateDepth(nodes: List<MobileDailyTemplateNode>, node: MobileDailyTemplateNode): Int {
    var depth = 0
    var parent = node.parent
    while (parent != null && depth < 8) { depth++; parent = nodes.firstOrNull { it.id == parent }?.parent }
    return depth
}

private fun moveTemplateSibling(nodes: List<MobileDailyTemplateNode>, node: MobileDailyTemplateNode, direction: Int): List<MobileDailyTemplateNode> {
    val siblings = nodes.filter { it.parent == node.parent }
    val target = siblings.getOrNull(siblings.indexOf(node) + direction) ?: return nodes
    val copy = nodes.toMutableList()
    val from = copy.indexOf(node)
    val to = copy.indexOf(target)
    copy[from] = target
    copy[to] = node
    return templateOrder(copy)
}

// Save only the local editable draft across configuration changes. The server
// revision is always re-read, never restored as the authoritative config.
private val templateNodesSaver = listSaver<List<MobileDailyTemplateNode>, Any>(
    save = { nodes -> listOf("v2") + nodes.flatMap {
        listOf(it.id.toLong(), it.parent?.toLong() ?: -1L, it.text, it.taskStatus.orEmpty(),
            it.presentation?.heading.orEmpty(), it.presentation?.icon.orEmpty())
    } },
    restore = { values ->
        val v2 = values.firstOrNull() == "v2"
        val records = if (v2) values.drop(1).chunked(6) else values.chunked(4)
        records.map { row ->
            MobileDailyTemplateNode((row[0] as Long).toUInt(), (row[1] as Long).takeIf { it >= 0 }?.toUInt(),
                row[2] as String, (row[3] as String).takeUnless { it.isEmpty() },
                if (v2) templatePresentation((row[4] as String).takeUnless { it.isEmpty() },
                    (row[5] as String).takeUnless { it.isEmpty() }) else null)
        }
    },
)

@Composable
internal fun DailyTemplateSettingsScreen(
    model: NoteViewModel, session: SessionId, onClose: () -> Unit, modifier: Modifier = Modifier,
) {
    key(model, session) {
        DailyTemplateSettingsContent(session, onClose, modifier,
            read = { model.dailyTemplate(session) },
            save = { revision, enabled, today, nodes -> model.saveDailyTemplate(session, revision, enabled, today, nodes) })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DailyTemplateSettingsContent(
    session: SessionId, onClose: () -> Unit, modifier: Modifier = Modifier,
    read: suspend () -> GraphResult<MobileDailyTemplateConfig>,
    save: suspend (Long, Boolean, String, List<MobileDailyTemplateNode>) -> GraphResult<MobileDailyTemplateConfig>,
) {
    var config by remember(session) { mutableStateOf<MobileDailyTemplateConfig?>(null) }
    var editRevision by rememberSaveable(session.value) { mutableStateOf<Long?>(null) }
    var nodes by rememberSaveable(session.value, stateSaver = templateNodesSaver) {
        mutableStateOf<List<MobileDailyTemplateNode>>(emptyList())
    }
    var enabled by rememberSaveable(session.value) { mutableStateOf(false) }
    var preview by rememberSaveable(session.value) { mutableStateOf(false) }
    var selected by remember(session) { mutableStateOf<UInt?>(null) }
    var busy by remember(session) { mutableStateOf(true) }
    var problem by remember(session) { mutableStateOf<GraphProblem?>(null) }
    var reload by remember(session) { mutableIntStateOf(0) }
    var confirmDiscard by remember(session) { mutableStateOf(false) }
    var confirmReload by remember(session) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(session, reload) {
        busy = true
        problem = null
        config = null
        when (val result = read()) {
            is GraphResult.Ok -> {
                config = result.value
                if (editRevision == null) {
                    editRevision = result.value.revision
                    nodes = result.value.nodes
                    enabled = result.value.enabled
                }
            }
            is GraphResult.Failed -> problem = result.problem
        }
        busy = false
    }
    val current = config
    val stale = current != null && editRevision != null && editRevision != current.revision
    val dirty = editRevision != null && (current == null || stale || enabled != current.enabled || nodes != current.nodes)
    val editable = !busy && current != null && editRevision != null && !stale
    val valid = !enabled || nodes.isNotEmpty()
    fun requestClose() { if (!busy) { if (dirty) confirmDiscard = true else onClose() } }
    fun requestReload() {
        if (dirty) confirmReload = true
        else { editRevision = null; reload++ }
    }
    fun update(node: MobileDailyTemplateNode) { nodes = nodes.map { if (it.id == node.id) node else it } }
    fun addNode(parent: UInt?) {
        if (nodes.size >= 64) return
        val id = (1u..65u).first { candidate -> nodes.none { it.id == candidate } }
        nodes = templateOrder(nodes + MobileDailyTemplateNode(id, parent, "", null, null))
        selected = id
    }
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val tasks = stringResource(R.string.daily_template_starter_tasks)
    val notes = stringResource(R.string.daily_template_starter_notes)
    val review = stringResource(R.string.daily_template_starter_review)
    BackHandler { requestClose() }
    Column(modifier.testTag("daily-template-settings-screen")) {
        Surface(tonalElevation = 2.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(enabled = !busy, onClick = { requestClose() }) { Text(stringResource(R.string.workspace_back)) }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.journal_settings), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.daily_template_title), style = MaterialTheme.typography.titleLarge)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !preview, onClick = { preview = false }, label = { Text(stringResource(R.string.daily_template_edit)) })
                    FilterChip(selected = preview, onClick = { preview = true }, label = { Text(stringResource(R.string.daily_template_preview)) })
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.daily_template_help), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (problem != null || stale) {
                Text(if (stale) stringResource(R.string.daily_template_stale) else stringResource(problem!!.messageResource()),
                    color = MaterialTheme.colorScheme.error)
                TextButton(enabled = !busy, onClick = { requestReload() }) {
                    Text(stringResource(if (dirty) R.string.daily_template_reload_discard else R.string.daily_template_reload))
                }
            }
            if (current == null) {
                if (busy) CircularProgressIndicator()
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.daily_template_enabled), style = MaterialTheme.typography.titleMedium)
                    Switch(checked = enabled, enabled = editable, onCheckedChange = { enabled = it })
                }
                if (preview) {
                    Text(stringResource(R.string.daily_template_preview_help), style = MaterialTheme.typography.bodySmall)
                    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (nodes.isEmpty()) Text(stringResource(R.string.daily_template_preview_empty))
                            for (node in nodes) key(node.id) {
                                Row(Modifier.fillMaxWidth().padding(start = (templateDepth(nodes, node)*12).dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                                    Text(when (node.taskStatus) { "todo" -> "□"; "doing" -> "◐"; "done" -> "☑"; "cancelled" -> "⊘"; else -> "•" })
                                    Column(Modifier.weight(1f)) {
                                        JournalReadingText(node.text.ifEmpty { stringResource(R.string.daily_template_empty_block) },
                                            metrics, done = node.taskStatus == "done", muted = node.text.isEmpty(),
                                            presentation = node.presentation)
                                        if (node.taskStatus != null) Text(stringResource(templateStatusLabel(node.taskStatus)),
                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (nodes.isEmpty()) TextButton(enabled = editable, onClick = {
                        nodes = listOf(MobileDailyTemplateNode(1u, null, tasks, null, MobileBlockPresentation("h2", "tasks")),
                            MobileDailyTemplateNode(2u, 1u, "", "todo", null),
                            MobileDailyTemplateNode(3u, null, notes, null, MobileBlockPresentation("h2", "notes")),
                            MobileDailyTemplateNode(4u, null, review, null, MobileBlockPresentation("h2", "review")))
                    }) { Text(stringResource(R.string.daily_template_use_starter)) }
                    for (node in nodes) key(node.id) {
                        val depth = templateDepth(nodes, node)
                        val siblings = nodes.filter { it.parent == node.parent }
                        val position = siblings.indexOf(node)
                        val descendants = templateSubtree(nodes, node.id)
                        val height = nodes.filter { it.id in descendants }.maxOf { templateDepth(nodes, it) } - depth
                        val active = selected == node.id
                        Surface(Modifier.fillMaxWidth().padding(start = (depth * 10).dp), shape = MaterialTheme.shapes.medium,
                            color = if (active) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                var statusMenu by remember { mutableStateOf(false) }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) {
                                        TextButton(enabled = editable, onClick = { selected = node.id; statusMenu = true }) { Text(stringResource(templateStatusLabel(node.taskStatus))) }
                                        DropdownMenu(expanded = statusMenu, onDismissRequest = { statusMenu = false }) {
                                            listOf(null, "todo", "doing", "done", "cancelled").forEach { status ->
                                                DropdownMenuItem(text = { Text(stringResource(templateStatusLabel(status))) }, onClick = { statusMenu = false; update(node.copy(taskStatus = status)) })
                                            }
                                        }
                                    }
                                    TextButton(enabled = editable, onClick = { selected = if (active) null else node.id }) {
                                        Text(stringResource(if (active) R.string.daily_template_hide_actions else R.string.daily_template_actions))
                                    }
                                }
                                val icon = templateIcon(node.presentation?.icon)
                                val leadingIcon: (@Composable () -> Unit)? = if (icon == null) null else ({ Text(icon.glyph) })
                                OutlinedTextField(value = node.text, textStyle = journalBlockTextStyle(presentation = node.presentation).forUserContent(node.text),
                                    leadingIcon = leadingIcon,
                                    onValueChange = { update(node.copy(text = it)); selected = node.id }, enabled = editable,
                                    modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) selected = node.id },
                                    label = { Text(stringResource(R.string.daily_template_block)) })
                                if (active) {
                                    TemplatePresentationChoices(node.presentation, editable) { presentation -> update(node.copy(presentation = presentation)) }
                                }
                                if (active) FlowRow {
                                    TextButton(enabled = editable && position > 0, onClick = { nodes = moveTemplateSibling(nodes, node, -1) }) { Text(stringResource(R.string.daily_template_up)) }
                                    TextButton(enabled = editable && position < siblings.lastIndex, onClick = { nodes = moveTemplateSibling(nodes, node, 1) }) { Text(stringResource(R.string.daily_template_down)) }
                                    TextButton(enabled = editable && position > 0 && depth + height < 7, onClick = {
                                        nodes = templateOrder(nodes.map { if (it.id == node.id) node.copy(parent = siblings[position - 1].id) else it })
                                    }) { Text(stringResource(R.string.daily_template_indent)) }
                                    TextButton(enabled = editable && node.parent != null, onClick = {
                                        val parent = nodes.first { it.id == node.parent }
                                        val rest = nodes.filter { it.id != node.id }.toMutableList()
                                        val last = rest.indexOfLast { it.id in templateSubtree(nodes, parent.id) }
                                        rest.add(last + 1, node.copy(parent = parent.parent))
                                        nodes = templateOrder(rest)
                                    }) { Text(stringResource(R.string.daily_template_outdent)) }
                                    TextButton(enabled = editable && depth < 7 && nodes.size < 64, onClick = { addNode(node.id) }) { Text(stringResource(R.string.daily_template_child)) }
                                    TextButton(enabled = editable, onClick = { nodes = nodes.filterNot { it.id in descendants }; selected = null }) {
                                        Text(stringResource(if (descendants.size > 1) R.string.daily_template_remove_tree else R.string.daily_template_remove))
                                    }
                                }
                            }
                        }
                    }
                    OutlinedButton(enabled = editable && nodes.size < 64, onClick = { addNode(null) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.daily_template_add))
                    }
                }
            }
        }
        Surface(tonalElevation = 2.dp) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (dirty) stringResource(R.string.unsaved) else if (current != null) stringResource(R.string.daily_template_saved) else "",
                    Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                TextButton(enabled = !busy, onClick = { requestClose() }) { Text(stringResource(R.string.daily_template_cancel)) }
                Button(enabled = editable && dirty && valid, onClick = {
                    val revision = editRevision ?: return@Button
                    busy = true; problem = null
                    scope.launch {
                        when (val result = save(revision, enabled, LocalDate.now().toString(), nodes)) {
                            is GraphResult.Ok -> {
                                config = result.value; editRevision = result.value.revision
                                enabled = result.value.enabled; nodes = result.value.nodes
                            }
                            is GraphResult.Failed -> problem = result.problem
                        }
                        busy = false
                    }
                }) { Text(stringResource(R.string.daily_template_save)) }
            }
        }
    }
    if (confirmDiscard || confirmReload) AlertDialog(
        onDismissRequest = { confirmDiscard = false; confirmReload = false },
        title = { Text(stringResource(R.string.daily_template_discard_title)) },
        text = { Text(stringResource(R.string.daily_template_discard_message)) },
        confirmButton = {
            TextButton(onClick = {
                val doReload = confirmReload
                confirmDiscard = false; confirmReload = false
                if (doReload) { editRevision = null; reload++ } else onClose()
            }) { Text(stringResource(R.string.daily_template_discard)) }
        },
        dismissButton = { TextButton(onClick = { confirmDiscard = false; confirmReload = false }) { Text(stringResource(R.string.daily_template_cancel)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplatePresentationChoices(style: MobileBlockPresentation?, enabled: Boolean, onChange: (MobileBlockPresentation?) -> Unit) {
    var headingMenu by remember { mutableStateOf(false) }
    var iconMenu by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            OutlinedButton(enabled = enabled, onClick = { headingMenu = true }) {
                Text(stringResource(templateHeadingLabel(style?.heading)))
            }
            DropdownMenu(expanded = headingMenu, onDismissRequest = { headingMenu = false }) {
                listOf(null, "h1", "h2", "h3").forEach { heading ->
                    DropdownMenuItem(text = { Text(stringResource(templateHeadingLabel(heading)),
                        style = journalBlockTextStyle(presentation = templatePresentation(heading, null))) },
                        onClick = { headingMenu = false; onChange(templatePresentation(heading, style?.icon)) })
                }
            }
        }
        Box {
            OutlinedButton(enabled = enabled, onClick = { iconMenu = true }) {
                val icon = templateIcon(style?.icon)
                Text(if (icon == null) stringResource(R.string.template_icon_none) else "${icon.glyph} ${stringResource(icon.label)}")
            }
            DropdownMenu(expanded = iconMenu, onDismissRequest = { iconMenu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.template_icon_none)) },
                    onClick = { iconMenu = false; onChange(templatePresentation(style?.heading, null)) })
                templateIcons.forEach { icon ->
                    DropdownMenuItem(text = { Text("${icon.glyph} ${stringResource(icon.label)}") },
                        onClick = { iconMenu = false; onChange(templatePresentation(style?.heading, icon.id)) })
                }
            }
        }
    }
}

private fun templateStatusLabel(status: String?): Int = when (status) {
    "todo" -> R.string.daily_template_todo
    "doing" -> R.string.daily_template_doing
    "done" -> R.string.daily_template_done
    "cancelled" -> R.string.daily_template_cancelled
    else -> R.string.daily_template_plain
}
