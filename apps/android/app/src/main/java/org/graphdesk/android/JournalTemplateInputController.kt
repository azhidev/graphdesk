package org.graphdesk.android

import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.graphdesk.ffi.JournalStructureResult
import org.graphdesk.ffi.MobileJournalTemplateDisposition
import org.graphdesk.ffi.MobileJournalTemplatePreview
import org.graphdesk.ffi.MobileTemplateFirstInput
import org.graphdesk.ffi.MobileTemplateTarget
import java.util.UUID

internal fun templateField(content: String, caret: Int) =
    TextFieldValue(content, androidx.compose.ui.text.TextRange(caret.coerceIn(0, content.length)))

internal data class TemplateDay(val session: SessionId, val graph: String, val date: String)

internal data class TemplateIntent(
    val request: String, val date: String, val page: String?, val revision: Long,
    val node: UInt, val content: String, val caret: Int,
) {
    fun input() = MobileTemplateFirstInput(request, date, page, revision, MobileTemplateTarget.Edit(node), content)

    fun matchesEdit(receipt: JournalStructureResult): Boolean {
        val outline = receipt.outline
        val row = outline.blocks.singleOrNull { it.id == receipt.focusId } ?: return false
        // Editing a fresh seed advances its text revision from zero to one.
        return row.id.isNotBlank() && row.revision == 1L && row.content == content &&
            outline.page.id.isNotBlank() && outline.page.journalDate == date && (page == null || page == outline.page.id)
    }
}

internal enum class TemplateMode { Preview, Ordinary, Error }

internal fun templateMode(
    day: TemplateDay, page: String?, preview: MobileJournalTemplatePreview, revision: Long?,
): TemplateMode {
    if (preview.date != day.date || preview.hasBlocks || preview.page?.id != page ||
        (preview.page != null && preview.page?.journalDate != day.date) ||
        (revision != null && preview.config.revision != revision)) return TemplateMode.Error
    return when (preview.disposition) {
        MobileJournalTemplateDisposition.ELIGIBLE_PREVIEW ->
            if (preview.config.enabled && preview.config.nodes.isNotEmpty()) TemplateMode.Preview else TemplateMode.Error
        MobileJournalTemplateDisposition.DISABLED,
        MobileJournalTemplateDisposition.MANUAL_PREVIEW_ONLY,
        MobileJournalTemplateDisposition.EXCLUDED -> TemplateMode.Ordinary
        else -> TemplateMode.Error
    }
}

// One instance per preview field lifetime. Finish only after the field has
// become read-only or left composition, so queued IME commits join the drain.
internal class TemplateTyping(val finish: suspend () -> Unit = {}) {
    val changes = Channel<Unit>(Channel.CONFLATED)
}

internal data class TemplatePending(
    val record: TemplateRecord? = null, val busy: Boolean = false,
    val persisted: TemplateRecord? = null, val storageError: Boolean = false,
    val typing: TemplateTyping? = null,
    val handedOff: Boolean = false,
) {
    val intent get() = record?.intent
    val durable get() = record != null && record == persisted
    val blocksSwitch get() = busy || (record != null && !durable)
}

/** Main-confined. A missing entry means recovery hasn't been checked yet. */
internal class JournalTemplateInputController(
    private val scope: CoroutineScope,
    private val storage: TemplateStorage,
    private val active: (TemplateDay) -> Boolean,
    private val commit: suspend (SessionId, MobileTemplateFirstInput) -> GraphResult<JournalStructureResult>,
    private val invalidate: (SessionId) -> Unit,
    private val canSubmit: (TemplateDay) -> Boolean = { true },
    private val followUp: suspend (TemplateDay, JournalStructureResult, TemplateText) -> Boolean = { _, _, _ -> false },
) {
    private val states = MutableStateFlow<Map<TemplateDay, TemplatePending>>(emptyMap())
    val pending = states.asStateFlow()
    val blocksSwitch get() = states.value.values.any { it.blocksSwitch }

    private fun publish(day: TemplateDay, state: TemplatePending) {
        states.value = states.value + (day to state)
    }

    fun forgetSession() {
        check(!blocksSwitch)
        states.value = emptyMap()
    }

    suspend fun inspect(day: TemplateDay) {
        if (!active(day)) return
        val before = states.value[day]
        if (before != null && (!before.storageError || before.intent != null)) return
        val loaded = try {
            val record = storage.readRecord(day)
            TemplatePending(record, persisted = record)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            TemplatePending(storageError = true)
        }
        if (active(day) && states.value[day] === before) publish(day, loaded)
    }

    fun accept(
        day: TemplateDay, page: String?, preview: MobileJournalTemplatePreview, revision: Long?,
        selected: UInt?, node: UInt, value: TextFieldValue,
        current: () -> Boolean, typing: TemplateTyping? = null,
        adopt: (TemplateIntent, JournalStructureResult) -> Boolean,
    ): Boolean {
        if (states.value[day] != TemplatePending() || !active(day) || !canSubmit(day) || !current() ||
            selected != node || value.composition != null || value.text.isBlank() ||
            templateMode(day, page, preview, revision) != TemplateMode.Preview) return false
        val source = preview.config.nodes.singleOrNull { it.id == node } ?: return false
        if (value.text == source.text) return false
        // Some keyboards send Enter as a newline even with ImeAction.Done.
        val inserted = value.selection.end - 1
        if (value.text.length == source.text.length + 1 && value.text.getOrNull(inserted) == '\n' &&
            value.text.removeRange(inserted, inserted + 1) == source.text) return false
        val intent = TemplateIntent(UUID.randomUUID().toString(), day.date, page,
            preview.config.revision, node, value.text, value.selection.end)
        submit(day, TemplatePending(TemplateRecord(intent), typing = typing), current, adopt)
        return true
    }

    fun continueTyping(day: TemplateDay, typing: TemplateTyping, node: UInt, value: TextFieldValue): Boolean {
        val state = states.value[day] ?: return false
        val record = state.record ?: return false
        if (!active(day) || !canSubmit(day) || state.typing !== typing || record.intent.node != node) return false
        if (value.composition != null || value.text == (record.later?.text ?: record.intent.content)) return true
        val latest = record.copy(later = TemplateText(value.text, value.selection.end))
        publish(day, state.copy(record = latest))
        typing.changes.trySend(Unit)
        return true
    }

    fun retry(day: TemplateDay, intent: TemplateIntent, current: () -> Boolean,
              adopt: (TemplateIntent, JournalStructureResult) -> Boolean) {
        val state = states.value[day] ?: return
        if (!active(day) || !canSubmit(day) || !current() || state.busy || state.intent != intent) return
        // Cleanup can fail after the editor has already accepted more input.
        if (state.handedOff) removeReviewed(day, state) else submit(day, state, current, adopt)
    }

    private fun submit(day: TemplateDay, initial: TemplatePending, current: () -> Boolean,
                       adopt: (TemplateIntent, JournalStructureResult) -> Boolean) {
        val intent = requireNotNull(initial.intent)
        val typing = initial.typing
        fun latest() = states.value.getValue(day)
        fun valid() = active(day) && canSubmit(day) && current()
        publish(day, initial.copy(busy = true, storageError = false))
        scope.launch {
            var finished = false
            suspend fun persist(record: TemplateRecord) {
                try {
                    storage.persistRecord(day, latest().persisted, record)
                    publish(day, latest().copy(persisted = record))
                } catch (failure: Exception) {
                    publish(day, latest().copy(storageError = true))
                    throw failure
                }
            }
            try {
                persist(requireNotNull(latest().record))
                // One writer, including while the first receipt is outstanding.
                // Coalesce notifications, never replace a newer snapshot on IO return.
                val result = coroutineScope {
                    if (typing != null) launch(start = CoroutineStart.UNDISPATCHED) {
                        for (signal in typing.changes) {
                            val state = latest()
                            if (state.durable) continue
                            try {
                                persist(requireNotNull(state.record))
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                // Keep the latest value visible for an explicit retry.
                                break
                            }
                        }
                    }
                    try {
                        if (valid()) commit(day.session, intent.input()) else null
                    } finally {
                        try {
                            typing?.finish?.invoke()
                        } finally {
                            publish(day, latest().copy(typing = null))
                            typing?.changes?.close()
                        }
                    }
                }
                if (result !is GraphResult.Ok || !active(day)) return@launch
                invalidate(day.session)
                val state = latest()
                if (!state.durable || state.storageError || !valid()) return@launch
                val record = requireNotNull(state.record)
                if (!intent.matchesEdit(result.value) || !adopt(intent, result.value)) return@launch
                if (!active(day) || !canSubmit(day)) return@launch
                if (record.later != null && !followUp(day, result.value, record.later)) return@launch
                if (!active(day) || !canSubmit(day)) return@launch
                publish(day, state.copy(handedOff = true))
                try {
                    storage.removeRecord(day, record)
                    finished = true
                } catch (failure: Exception) {
                    publish(day, latest().copy(storageError = true))
                    throw failure
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Commit may already have succeeded. Only the original receipt can resolve it.
            } finally {
                typing?.changes?.close()
                publish(day, if (finished) TemplatePending() else latest().copy(busy = false, typing = null))
            }
        }
    }

    fun discard(day: TemplateDay, confirmed: TemplatePending) = removeReviewed(day, confirmed)

    private fun removeReviewed(day: TemplateDay, confirmed: TemplatePending) {
        if (!active(day) || confirmed.busy || states.value[day] !== confirmed) return
        val record = confirmed.record ?: return
        publish(day, confirmed.copy(busy = true))
        scope.launch {
            var finished = false
            try {
                storage.removeRecord(day, confirmed.persisted ?: record)
                finished = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep both copies for review if the file no longer matches.
            } finally {
                publish(day, if (finished) TemplatePending() else confirmed.copy(storageError = true))
            }
        }
    }
}
