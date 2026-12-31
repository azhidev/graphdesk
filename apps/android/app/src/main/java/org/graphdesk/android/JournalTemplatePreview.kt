package org.graphdesk.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import org.graphdesk.ffi.MobileJournalTemplatePreview

/** Only local Compose state owns selection and unfinished IME input. */
@Composable
internal fun JournalTemplatePreview(
    preview: MobileJournalTemplatePreview,
    pending: TemplatePending,
    continueTyping: ((TemplateTyping, UInt, TextFieldValue) -> Boolean)? = null,
    accept: (UInt?, UInt, TextFieldValue, TemplateTyping?, () -> Boolean) -> Boolean,
) {
    val metrics = journalMetrics(LocalConfiguration.current.screenWidthDp, LocalJournalCompact.current)
    val geometry = journalBlockGeometry(metrics)
    val nodes = remember(preview) { templateOrder(preview.config.nodes) }
    var selected by remember(preview) { mutableStateOf<UInt?>(null) }
    var submitted by remember(preview) { mutableStateOf(false) }
    var closing by remember(preview) { mutableStateOf(false) }
    val closed = remember(preview) { CompletableDeferred<Unit>() }
    val typing = remember(preview) { TemplateTyping { closing = true; closed.await() } }
    DisposableEffect(typing) { onDispose { closed.complete(Unit) } }
    val locked = pending.intent != null || submitted
    if (closing && selected == null) SideEffect { closed.complete(Unit) }
    Column(Modifier.fillMaxWidth()) {
        for (node in nodes) key(preview.date, preview.config.revision, node.id) {
            var value by remember(node) { mutableStateOf(templateField(node.text, node.text.length)) }
            val depth = templateDepth(nodes, node)
            val finish = closing && selected == node.id && value.composition == null
            if (finish) SideEffect { closed.complete(Unit) }
            val continuing = continueTyping != null && submitted && selected == node.id &&
                !finish && !closed.isCompleted && (pending.intent == null ||
                    (pending.typing === typing && pending.intent?.node == node.id))
            val shown = if (submitted) value else pending.record?.takeIf { it.intent.node == node.id }?.let {
                it.later?.let { later -> templateField(later.text, later.caret) }
                    ?: templateField(it.intent.content, it.intent.caret)
            } ?: value
            JournalOutlineRowFrame(metrics, journalIndent(depth, metrics.step, metrics.maxIndent)) {
                Box(Modifier.width(geometry.leadingWidth).heightIn(min = metrics.checkHeight),
                    contentAlignment = Alignment.Center) {
                    val status = node.taskStatus
                    if (status != null) JournalTaskGlyph(status)
                    else JournalBulletDot(root = depth == 0, hasChildren = nodes.any { it.parent == node.id }, folded = false)
                }
                templateIcon(node.presentation?.icon)?.let {
                    Text(it.glyph, Modifier.padding(top = geometry.verticalPadding, end = 6.dp))
                }
                BasicTextField(
                    value = shown,
                    readOnly = locked && !continuing,
                    onValueChange = { next ->
                        if (submitted && selected == node.id && continueTyping != null) {
                            if (!closed.isCompleted && continueTyping(typing, node.id, next)) value = next
                        } else if (!locked && !submitted && selected == node.id) {
                            val changed = next.text != value.text || value.composition != null
                            value = next
                            if (changed && next.composition == null && accept(selected, node.id, next,
                                typing.takeIf { continueTyping != null }) {
                                selected == node.id
                            }) submitted = true
                        }
                    },
                    modifier = Modifier.weight(1f).heightIn(min = metrics.checkHeight)
                        .padding(vertical = geometry.verticalPadding)
                        .testTag("journal-template:${preview.date}:${node.id}")
                        .onFocusChanged {
                            if (it.isFocused) selected = node.id
                            else if (selected == node.id) {
                                selected = null
                                if (!submitted) value = templateField(node.text, node.text.length)
                            }
                        },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    textStyle = journalBlockTextStyle(node.taskStatus == "done", node.presentation)
                        .forUserContent(shown.text),
                    cursorBrush = SolidColor(LocalJournalColors.current.accent),
                )
            }
        }
    }
}

@Composable
internal fun TemplateLookupError(reload: () -> Unit) {
    Text(stringResource(R.string.template_lookup_failed), color = MaterialTheme.colorScheme.error)
    TextButton(onClick = reload) { Text(stringResource(R.string.recovery_retry)) }
}

@Composable
internal fun TemplateRecovery(
    pending: TemplatePending, retry: (TemplateIntent) -> Unit, discard: (TemplatePending) -> Unit,
) {
    val intent = pending.intent ?: return
    if (pending.busy) {
        Text(stringResource(if (pending.storageError) R.string.template_storage_error else R.string.template_input_saving))
        return
    }
    var confirm by remember(pending) { mutableStateOf(false) }
    Column {
        Text(stringResource(if (pending.storageError) R.string.template_storage_error else R.string.template_review),
            color = MaterialTheme.colorScheme.error)
        val later = pending.record?.later
        if (later != null) Text(stringResource(R.string.template_first_input))
        SelectionContainer { Text(intent.content, style = journalBlockTextStyle().forUserContent(intent.content)) }
        val previous = pending.persisted?.later
        if (previous != null && previous != later) {
            Text(stringResource(R.string.template_previous_input))
            SelectionContainer { Text(previous.text, style = journalBlockTextStyle().forUserContent(previous.text)) }
        }
        if (later != null) {
            Text(stringResource(if (later.text.isBlank()) R.string.template_later_blank else R.string.template_later_input))
            SelectionContainer { Text(later.text, style = journalBlockTextStyle().forUserContent(later.text)) }
        }
        Row {
            TextButton(onClick = { retry(intent) }) { Text(stringResource(R.string.recovery_retry)) }
            TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.template_discard)) }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        text = { Text(stringResource(if (pending.record?.later != null) R.string.template_discard_both else R.string.template_confirm_discard)) },
        confirmButton = {
            TextButton(onClick = { confirm = false; discard(pending) }) { Text(stringResource(R.string.template_discard)) }
        },
        dismissButton = {
            TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) }
        },
    )
}
