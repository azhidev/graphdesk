-- Durable per-date terminal outcomes; absent means eligible but not yet written.
-- No foreign key: deleting a journal must retain its date history.
CREATE TABLE journal_template_state (
    date TEXT PRIMARY KEY NOT NULL CHECK(
        length(date) = 10 AND date GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]'
        AND date(date, '+0 days') IS NOT NULL AND date(date, '+0 days') = date
    ),
    outcome TEXT NOT NULL CHECK(outcome IN ('legacy', 'applied', 'skipped', 'deleted'))
) STRICT;

INSERT INTO journal_template_state(date,outcome) SELECT date,'legacy' FROM journals;

-- Preserve terminal status on deletion, including cascading page deletion.
CREATE TRIGGER journal_template_remember_delete BEFORE DELETE ON journals
BEGIN
    INSERT INTO journal_template_state(date,outcome) VALUES(OLD.date,'deleted')
    ON CONFLICT(date) DO NOTHING;
END;

-- Prevent bypassing the first-write protocol, including an already-open older writer.
CREATE TRIGGER journal_template_require_outcome BEFORE INSERT ON blocks
WHEN EXISTS(SELECT 1 FROM journals j WHERE j.page_id=NEW.page_id
    AND NOT EXISTS(SELECT 1 FROM journal_template_state s WHERE s.date=j.date))
BEGIN
    SELECT RAISE(ABORT, 'journal first write requires template outcome');
END;
