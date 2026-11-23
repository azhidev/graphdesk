-- Self-reported analytics only. An absent answer is Unknown at revision 0;
-- a correction to Unknown keeps its row so stale revisions cannot be reused.
CREATE TABLE habit_timeliness (
    graph_id TEXT NOT NULL,
    event_id TEXT NOT NULL,
    revision INTEGER NOT NULL CHECK(revision BETWEEN 1 AND 9007199254740991),
    answer TEXT NOT NULL CHECK(answer IN ('on_time','late','unknown')),
    PRIMARY KEY(graph_id,event_id),
    FOREIGN KEY(graph_id,event_id) REFERENCES habit_events(graph_id,id)
) STRICT;
