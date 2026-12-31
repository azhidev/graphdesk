package org.graphdesk.android

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.graphdesk.ffi.MobileHabitChange
import org.graphdesk.ffi.MobileReport

internal data class HabitWrite(val session: SessionId, val change: MobileHabitChange, val failed: Boolean = false)

internal class MobileHabits(private val graph: AndroidGraph, private val scope: CoroutineScope) {
    private val pending = MutableStateFlow<HabitWrite?>(null)
    val write = pending.asStateFlow()
    private val acknowledged = MutableStateFlow<SessionId?>(null)
    val saved = acknowledged.asStateFlow()
    private val changes = MutableStateFlow(0L)
    val revision = changes.asStateFlow()

    suspend fun list(session: SessionId, archived: Boolean, after: String?) = graph.habits(session, archived, after)
    suspend fun scheduled(session: SessionId, day: JournalHabitDay) = graph.scheduledHabits(session, day)
    suspend fun history(session: SessionId, habit: String, before: MobileReport?) = graph.reports(session, habit, before)

    fun submit(session: SessionId, change: MobileHabitChange) {
        val old = pending.value
        if (old != null && (!old.failed || old.session == session && old.change != change)) return
        val request = HabitWrite(session, change)
        acknowledged.value = null
        pending.value = request
        scope.launch {
            when (graph.changeHabit(session, change)) {
                is GraphResult.Ok -> {
                    acknowledged.value = session
                    changes.value++
                    pending.value = null
                }
                is GraphResult.Failed -> pending.value = request.copy(failed = true)
            }
        }
    }

    fun dismiss(session: SessionId) {
        if (pending.value?.let { it.failed && it.session == session } == true) pending.value = null
    }
}
