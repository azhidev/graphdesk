CREATE TABLE time_activities (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL UNIQUE CHECK (length(name) BETWEEN 1 AND 120)
) STRICT;

CREATE TABLE time_intervals (
    id TEXT PRIMARY KEY,
    activity_id TEXT NOT NULL REFERENCES time_activities(id),
    start_ms INTEGER NOT NULL,
    end_ms INTEGER CHECK (end_ms >= start_ms),
    revision INTEGER NOT NULL DEFAULT 0 CHECK (revision >= 0)
) STRICT;

CREATE UNIQUE INDEX time_one_open_per_activity ON time_intervals(activity_id) WHERE end_ms IS NULL;
CREATE INDEX time_history_order ON time_intervals(start_ms DESC, id DESC) WHERE end_ms IS NOT NULL;

-- Receipts include no-op Starts. Do not let a retry of one create a new interval
-- after the open interval which suppressed it has already ended.
CREATE TABLE time_requests (
    id TEXT PRIMARY KEY,
    payload TEXT NOT NULL
) STRICT;
