-- Graph-local template preferences, default disabled. Migration 013 remains unchanged.
CREATE TABLE daily_template_config (
    singleton INTEGER PRIMARY KEY CHECK(singleton=1),
    revision INTEGER NOT NULL CHECK(revision>=0),
    enabled INTEGER NOT NULL CHECK(enabled IN (0,1)),
    eligible_from TEXT CHECK(eligible_from IS NULL OR (
        length(eligible_from)=10 AND eligible_from GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]'
        AND date(eligible_from,'+0 days') IS NOT NULL AND date(eligible_from,'+0 days')=eligible_from
    )),
    nodes_json TEXT NOT NULL CHECK(json_valid(nodes_json) AND length(CAST(nodes_json AS BLOB))<=16384),
    CHECK(enabled=0 OR eligible_from IS NOT NULL)
) STRICT;
INSERT INTO daily_template_config VALUES(1,0,0,NULL,'[]');

-- An already-open schema-13 writer must not silently skip an eligible pending day.
-- This is not a full mixed-version lock; older clients must be closed before upgrade.
CREATE TRIGGER daily_template_require_eligible_apply BEFORE INSERT ON journal_template_state
WHEN NEW.outcome='skipped'
 AND NOT EXISTS(SELECT 1 FROM journal_template_state WHERE date=NEW.date)
 AND EXISTS(SELECT 1 FROM daily_template_config WHERE singleton=1 AND enabled=1 AND NEW.date>=eligible_from)
BEGIN
    SELECT RAISE(ABORT,'eligible daily template requires current writer');
END;
