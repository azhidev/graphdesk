-- At most one reminder state and one retry receipt per positive habit.
-- Keep the generation after cancellation to prevent stale Snooze writes.
CREATE TABLE habit_snoozes (
    graph_id TEXT NOT NULL,
    habit_id TEXT NOT NULL,
    generation INTEGER NOT NULL CHECK(generation BETWEEN 1 AND 9007199254740991),
    occurrence INTEGER CHECK(occurrence BETWEEN -62135596800 AND 253402300799),
    set_at INTEGER CHECK(set_at BETWEEN -62135596800 AND 253402300799),
    requested_until INTEGER CHECK(requested_until BETWEEN -62135596800 AND 253402300799),
    effective_until INTEGER CHECK(effective_until BETWEEN -62135596800 AND 253402300799),
    last_id TEXT CHECK(length(last_id)=36),
    last_request TEXT CHECK(length(last_request)<=1024 AND json_valid(last_request)),
    PRIMARY KEY(graph_id,habit_id),
    FOREIGN KEY(graph_id,habit_id) REFERENCES habits(graph_id,id),
    CHECK((occurrence IS NULL AND set_at IS NULL AND requested_until IS NULL AND effective_until IS NULL)
       OR (occurrence IS NOT NULL AND set_at IS NOT NULL AND requested_until IS NOT NULL AND effective_until IS NOT NULL
           AND occurrence <= set_at AND set_at < effective_until AND effective_until <= requested_until)),
    CHECK((last_id IS NULL) = (last_request IS NULL))
) STRICT;
