package org.graphdesk.android

import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.UUID

internal data class TemplateText(val text: String, val caret: Int)
internal data class TemplateRecord(val intent: TemplateIntent, val later: TemplateText? = null)

internal interface TemplateStorage {
    suspend fun readRecord(day: TemplateDay): TemplateRecord?
    suspend fun persistRecord(day: TemplateDay, expected: TemplateRecord?, record: TemplateRecord)
    suspend fun removeRecord(day: TemplateDay, record: TemplateRecord)
}

/** The session is a live lease. Only the graph UUID and ISO date survive reopening. */
internal class JournalTemplatePendingStore(private val directory: File) : TemplateStorage {
    private companion object {
        const val LIMIT = 1024 * 1024
        val lock = templateFileLock
    }

    private fun file(day: TemplateDay): AtomicFile {
        require(UUID.fromString(day.graph).toString() == day.graph)
        require(LocalDate.parse(day.date).toString() == day.date)
        return AtomicFile(File(directory, "journal-input-${day.graph}-${day.date}.json"))
    }

    private fun encode(day: TemplateDay, record: TemplateRecord): String {
        val intent = record.intent
        val later = record.later
        require(intent.date == day.date && intent.content.isNotBlank())
        require(intent.caret in 0..intent.content.length && intent.content.length <= LIMIT)
        require(UUID.fromString(intent.request).toString() == intent.request)
        val json = JSONObject().put("version", if (later == null) 1 else 2).put("graph", day.graph)
            .put("date", intent.date).put("request", intent.request)
            .put("page", intent.page ?: JSONObject.NULL).put("revision", intent.revision)
            .put("node", intent.node.toLong()).put("content", intent.content)
            .put("caret", intent.caret)
        if (later != null) {
            require(later.caret in 0..later.text.length && later.text.length <= LIMIT)
            json.put("later", later.text).put("laterCaret", later.caret)
        }
        return json.toString()
    }

    private fun read(day: TemplateDay, file: AtomicFile): TemplateRecord? {
        val base = file.baseFile
        if (!base.exists() && !File(base.path + ".bak").exists()) return null
        val bytes = file.openRead().use { stream ->
            require(stream.channel.size() in 1L..LIMIT.toLong())
            stream.readBytes()
        }
        val raw = bytes.decodeToString(throwOnInvalidSequence = true)
        val json = JSONObject(raw)
        val value = TemplateIntent(
            json.getString("request"), json.getString("date"),
            if (json.isNull("page")) null else json.getString("page"),
            json.getLong("revision"), json.getLong("node").toUInt(),
            json.getString("content"), json.getInt("caret"),
        )
        val record = TemplateRecord(value, when (json.getInt("version")) {
            1 -> null
            2 -> TemplateText(json.getString("later"), json.getInt("laterCaret"))
            else -> error("Unknown template input version")
        })
        // Also reject coercions, out-of-range numbers, missing fields and wrong scope/version.
        require(encode(day, record) == raw)
        return record
    }

    internal fun readLocked(day: TemplateDay) = read(day, file(day))

    suspend fun load(day: TemplateDay) = readRecord(day)?.intent
    suspend fun persist(day: TemplateDay, intent: TemplateIntent) = persistRecord(day, null, TemplateRecord(intent))
    suspend fun remove(day: TemplateDay, intent: TemplateIntent) = removeRecord(day, TemplateRecord(intent))

    override suspend fun readRecord(day: TemplateDay) = withContext(Dispatchers.IO) {
        synchronized(lock) { read(day, file(day)) }
    }

    override suspend fun persistRecord(day: TemplateDay, expected: TemplateRecord?, record: TemplateRecord) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val file = file(day)
            val previous = read(day, file)
            check(JournalTemplateCaptureStore(directory).readLocked(day.graph).none { it.date == day.date })
            if (previous == record) return@synchronized
            check(previous == expected && (previous == null || previous.intent == record.intent))
            val bytes = encode(day, record).encodeToByteArray(throwOnInvalidSequence = true)
            require(bytes.size <= LIMIT)
            val stream = file.startWrite()
            try {
                stream.write(bytes)
                stream.fd.sync()
                file.finishWrite(stream)
            } catch (failure: Exception) {
                file.failWrite(stream)
                throw failure
            }
            check(read(day, file) == record)
        }
    }

    override suspend fun removeRecord(day: TemplateDay, record: TemplateRecord) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val file = file(day)
            val previous = read(day, file)
            if (previous != null) {
                check(previous == record)
                file.delete()
                check(read(day, file) == null)
            }
        }
    }
}
