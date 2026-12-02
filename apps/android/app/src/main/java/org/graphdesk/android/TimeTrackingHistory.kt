package org.graphdesk.android

import java.time.Duration
import java.time.Instant
import java.time.ZoneId

internal class HistoryTiming(startMs: Long, endMs: Long, zone: ZoneId) {
    val start = Instant.ofEpochMilli(startMs).atZone(zone)
    val end = Instant.ofEpochMilli(endMs).atZone(zone)
    val elapsed: Duration = Duration.between(start.toInstant(), end.toInstant())
    val needsFullTimestamps: Boolean
        get() = start.toLocalDate() != end.toLocalDate() || start.offset != end.offset
}
