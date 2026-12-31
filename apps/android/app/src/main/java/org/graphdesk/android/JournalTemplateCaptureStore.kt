package org.graphdesk.android

import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.graphdesk.ffi.JournalStructureResult
import org.graphdesk.ffi.MobileJournalTemplateDisposition
import org.graphdesk.ffi.MobileJournalTemplatePreview
import org.graphdesk.ffi.MobileTemplateFirstInput
import org.graphdesk.ffi.MobileTemplateTarget
import org.graphdesk.ffi.StoredJournalDraft
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.UUID

internal data class CaptureAttempt(
    val request: String, val date: String, val page: String?, val revision: Long,
    val todo: Boolean, val content: String, val version: Long,
) {
    fun input() = MobileTemplateFirstInput(request, date, page, revision, MobileTemplateTarget.Capture(todo), content)
    fun draft() = StoredJournalDraft(request, date, content, version, false, todo)

    fun matches(result: JournalStructureResult): Boolean {
        val outline = result.outline
        val row = outline.blocks.singleOrNull { it.id == result.focusId } ?: return false
        return row.id.isNotBlank() && outline.page.id.isNotBlank() && outline.page.journalDate == date &&
            (page == null || page == outline.page.id) && row.parentId == null && row.revision == 0L &&
            row.content == content && row.taskStatus == (if (todo) "todo" else null)
    }
}

internal fun captureMode(day: TemplateDay, preview: MobileJournalTemplatePreview): TemplateMode {
    val page = preview.page
    if (preview.date != day.date || preview.config.revision < 0 ||
        (page != null && (page.id.isBlank() || page.journalDate != day.date))) return TemplateMode.Error
    if (preview.disposition == MobileJournalTemplateDisposition.EXISTING_CONTENT)
        return if (page != null && preview.hasBlocks) TemplateMode.Ordinary else TemplateMode.Error
    if (preview.disposition == MobileJournalTemplateDisposition.DISABLED && preview.config.enabled)
        return TemplateMode.Error
    return templateMode(day, page?.id, preview, null)
}

internal interface CaptureStorage {
    suspend fun load(graph: String): List<CaptureAttempt>
    suspend fun persist(day: TemplateDay, attempt: CaptureAttempt)
    suspend fun remove(day: TemplateDay, attempt: CaptureAttempt)
}

internal class CaptureIntegration(
    val store: CaptureStorage,
    val active: (TemplateDay) -> Boolean,
    val editFree: suspend (TemplateDay) -> Boolean,
    val preview: suspend (TemplateDay) -> MobileJournalTemplatePreview?,
    val commit: suspend (SessionId, MobileTemplateFirstInput) -> GraphResult<JournalStructureResult>,
    val adopt: (TemplateDay, CaptureAttempt, JournalStructureResult) -> Boolean,
)

// Serialize both first-input stores, including the check for the other path.
internal val templateFileLock = Any()

/** Keep an enumerable graph-local index so a crash between draft and receipt
 * removal still leaves a complete, explicitly retryable recovery item. */
internal class JournalTemplateCaptureStore(private val directory: File) : CaptureStorage {
    private val limit = 4 * 1024 * 1024

    private fun file(graph: String): AtomicFile {
        require(UUID.fromString(graph).toString() == graph)
        check(directory.isDirectory && directory.canRead())
        return AtomicFile(File(directory, "journal-captures-$graph.json"))
    }

    private fun encode(graph: String, values: List<CaptureAttempt>): String {
        val entries = JSONArray()
        val days = mutableSetOf<String>()
        val ids = mutableSetOf<String>()
        for (item in values) {
            require(days.add(item.date) && ids.add(item.request))
            require(LocalDate.parse(item.date).toString() == item.date)
            require(UUID.fromString(item.request).toString() == item.request)
            require(item.page == null || UUID.fromString(item.page).toString() == item.page)
            require(item.content.isNotBlank() && item.version >= 0 && item.revision >= 0)
            entries.put(JSONObject().put("request", item.request).put("date", item.date)
                .put("page", item.page ?: JSONObject.NULL).put("revision", item.revision)
                .put("todo", item.todo).put("content", item.content).put("version", item.version))
        }
        return JSONObject().put("format", 1).put("graph", graph).put("captures", entries).toString()
    }

    internal fun readLocked(graph: String): List<CaptureAttempt> {
        val file = file(graph)
        val base = file.baseFile
        if (!base.exists() && !File(base.path + ".bak").exists()) {
            check(!File(base.path + ".new").exists())
            return emptyList()
        }
        val raw = file.openRead().use {
            require(it.channel.size() in 1L..limit.toLong())
            it.readBytes().decodeToString(throwOnInvalidSequence = true)
        }
        val entries = JSONObject(raw).getJSONArray("captures")
        val values = List(entries.length()) { index ->
            val item = entries.getJSONObject(index)
            CaptureAttempt(item.getString("request"), item.getString("date"),
                if (item.isNull("page")) null else item.getString("page"),
                item.getLong("revision"), item.getBoolean("todo"), item.getString("content"), item.getLong("version"))
        }
        require(encode(graph, values) == raw)
        return values
    }

    private fun write(graph: String, values: List<CaptureAttempt>) {
        val bytes = encode(graph, values).encodeToByteArray(throwOnInvalidSequence = true)
        require(bytes.size <= limit)
        val file = file(graph)
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            stream.fd.sync()
            file.finishWrite(stream)
        } catch (failure: Exception) {
            file.failWrite(stream)
            throw failure
        }
        check(readLocked(graph) == values)
    }

    override suspend fun load(graph: String) = withContext(Dispatchers.IO) {
        synchronized(templateFileLock) { readLocked(graph) }
    }

    override suspend fun persist(day: TemplateDay, attempt: CaptureAttempt) = withContext(Dispatchers.IO) {
        synchronized(templateFileLock) {
            require(attempt.date == day.date)
            val previous = readLocked(day.graph)
            if (attempt !in previous) {
                check(JournalTemplatePendingStore(directory).readLocked(day) == null)
                write(day.graph, previous + attempt)
            }
        }
    }

    override suspend fun remove(day: TemplateDay, attempt: CaptureAttempt) = withContext(Dispatchers.IO) {
        synchronized(templateFileLock) {
            val previous = readLocked(day.graph)
            check(day.date == attempt.date && attempt in previous)
            write(day.graph, previous - attempt)
        }
    }
}
