package org.graphdesk.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import org.graphdesk.ffi.MobileDailyTemplateConfig
import org.graphdesk.ffi.MobileDailyTemplateNode
import java.time.LocalDate

private fun templateOrder(nodes: List<MobileDailyTemplateNode>): List<MobileDailyTemplateNode> =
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

private fun templateDepth(nodes: List<MobileDailyTemplateNode>, node: MobileDailyTemplateNode): Int {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DailyTemplateSettingsDialog(model: NoteViewModel, session: SessionId, onClose: () -> Unit) {
    var config by remember(model, session) { mutableStateOf<MobileDailyTemplateConfig?>(null) }
    var nodes by remember(model, session) { mutableStateOf<List<MobileDailyTemplateNode>>(emptyList()) }
    var enabled by remember(model, session) { mutableStateOf(false) }
    var busy by remember(model, session) { mutableStateOf(true) }
    var problem by remember(model, session) { mutableStateOf<GraphProblem?>(null) }
    var reload by remember(model, session) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(model, session, reload) {
        busy = true
        problem = null
        when (val result = model.dailyTemplate(session)) {
            is GraphResult.Ok -> { config = result.value; nodes = result.value.nodes; enabled = result.value.enabled }
            is GraphResult.Failed -> problem = result.problem
        }
        busy = false
    }
    val current = config
    val dirty = current != null && (enabled != current.enabled || nodes != current.nodes)
    fun update(node: MobileDailyTemplateNode) { nodes = nodes.map { if (it.id == node.id) node else it } }
    fun addNode(parent: UInt?) {
        if (nodes.size >= 64) return
        val id = (1u..65u).first { candidate -> nodes.none { it.id == candidate } }
        nodes = templateOrder(nodes + MobileDailyTemplateNode(id, parent, "", null))
    }
    val tasks = stringResource(R.string.daily_template_starter_tasks)
    val notes = stringResource(R.string.daily_template_starter_notes)
    val review = stringResource(R.string.daily_template_starter_review)
    AlertDialog(
        onDismissRequest = { if (!busy && !dirty) onClose() },
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(stringResource(R.string.daily_template_title)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.daily_template_help), style = MaterialTheme.typography.bodySmall)
                problem?.let { failure ->
                    Text(stringResource(failure.messageResource()), color = MaterialTheme.colorScheme.error)
                    TextButton(enabled = !busy, onClick = { reload++ }) {
                        Text(stringResource(if (dirty) R.string.daily_template_reload_discard else R.string.daily_template_reload))
                    }
                }
                if (current == null) {
                    if (busy) CircularProgressIndicator()
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.daily_template_enabled))
                        Switch(checked = enabled, enabled = !busy, onCheckedChange = { enabled = it })
                    }
                    if (nodes.isEmpty()) TextButton(enabled = !busy, onClick = {
                        nodes = listOf(MobileDailyTemplateNode(1u, null, tasks, null), MobileDailyTemplateNode(2u, 1u, "", "todo"), MobileDailyTemplateNode(3u, null, notes, null), MobileDailyTemplateNode(4u, null, review, null))
                    }) { Text(stringResource(R.string.daily_template_use_starter)) }
                    for (node in nodes) key(node.id) {
                        val depth = templateDepth(nodes, node)
                        val siblings = nodes.filter { it.parent == node.parent }
                        val position = siblings.indexOf(node)
                        val descendants = templateSubtree(nodes, node.id)
                        val height = nodes.filter { it.id in descendants }.maxOf { templateDepth(nodes, it) } - depth
                        Column(Modifier.padding(start = (depth * 10).dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            OutlinedTextField(value = node.text, onValueChange = { update(node.copy(text = it)) }, enabled = !busy,
                                modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.daily_template_block)) })
                            var statusMenu by remember { mutableStateOf(false) }
                            Box {
                                TextButton(enabled = !busy, onClick = { statusMenu = true }) { Text(stringResource(templateStatusLabel(node.taskStatus))) }
                                DropdownMenu(expanded = statusMenu, onDismissRequest = { statusMenu = false }) {
                                    listOf(null, "todo", "doing", "done", "cancelled").forEach { status ->
                                        DropdownMenuItem(text = { Text(stringResource(templateStatusLabel(status))) }, onClick = { statusMenu = false; update(node.copy(taskStatus = status)) })
                                    }
                                }
                            }
                            FlowRow {
                                TextButton(enabled = !busy && position > 0, onClick = { nodes = moveTemplateSibling(nodes, node, -1) }) { Text(stringResource(R.string.daily_template_up)) }
                                TextButton(enabled = !busy && position < siblings.lastIndex, onClick = { nodes = moveTemplateSibling(nodes, node, 1) }) { Text(stringResource(R.string.daily_template_down)) }
                                TextButton(enabled = !busy && position > 0 && depth + height < 7, onClick = {
                                    nodes = templateOrder(nodes.map { if (it.id == node.id) node.copy(parent = siblings[position - 1].id) else it })
                                }) { Text(stringResource(R.string.daily_template_indent)) }
                                TextButton(enabled = !busy && node.parent != null, onClick = {
                                    val parent = nodes.first { it.id == node.parent }
                                    val rest = nodes.filter { it.id != node.id }.toMutableList()
                                    val last = rest.indexOfLast { it.id in templateSubtree(nodes, parent.id) }
                                    rest.add(last + 1, node.copy(parent = parent.parent))
                                    nodes = templateOrder(rest)
                                }) { Text(stringResource(R.string.daily_template_outdent)) }
                                TextButton(enabled = !busy && depth < 7 && nodes.size < 64, onClick = { addNode(node.id) }) { Text(stringResource(R.string.daily_template_child)) }
                                TextButton(enabled = !busy, onClick = { nodes = nodes.filterNot { it.id in descendants } }) {
                                    Text(stringResource(if (descendants.size > 1) R.string.daily_template_remove_tree else R.string.daily_template_remove))
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                    TextButton(enabled = !busy && nodes.size < 64, onClick = { addNode(null) }) { Text(stringResource(R.string.daily_template_add)) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && current != null && dirty && (!enabled || nodes.isNotEmpty()), onClick = {
                val revision = current?.revision ?: return@TextButton
                busy = true; problem = null
                scope.launch {
                    when (val result = model.saveDailyTemplate(session, revision, enabled, LocalDate.now().toString(), nodes)) {
                        is GraphResult.Ok -> { config = result.value; onClose() }
                        is GraphResult.Failed -> problem = result.problem
                    }
                    busy = false
                }
            }) { Text(stringResource(R.string.daily_template_save)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text(stringResource(R.string.daily_template_cancel)) } },
    )
}

private fun templateStatusLabel(status: String?): Int = when (status) {
    "todo" -> R.string.daily_template_todo
    "doing" -> R.string.daily_template_doing
    "done" -> R.string.daily_template_done
    "cancelled" -> R.string.daily_template_cancelled
    else -> R.string.daily_template_plain
}
