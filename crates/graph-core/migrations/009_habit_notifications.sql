-- A bounded delivery watermark per habit. Claims are committed before handing
-- off to the OS; never automatically replay a claim (including after a crash).
CREATE TABLE habit_notification_ledger (
    graph_id TEXT NOT NULL,
    habit_id TEXT NOT NULL,
    occurrence INTEGER NOT NULL CHECK(occurrence BETWEEN -62135596800 AND 253402300799),
    snooze_generation INTEGER NOT NULL CHECK(snooze_generation BETWEEN 0 AND 9007199254740991),
    attempt_id TEXT NOT NULL CHECK(length(attempt_id)=36),
    attempted_at INTEGER NOT NULL CHECK(attempted_at BETWEEN -62135596800 AND 253402300799),
    api_state TEXT NOT NULL CHECK(api_state IN ('attempted','queued','failed')),
    PRIMARY KEY(graph_id,habit_id),
    FOREIGN KEY(graph_id,habit_id) REFERENCES habits(graph_id,id)
) STRICT;
CREATE INDEX habit_notification_attempt ON habit_notification_ledger(graph_id,attempt_id);
