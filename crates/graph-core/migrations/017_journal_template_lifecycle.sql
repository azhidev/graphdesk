-- Durable exclusions are independent of historical first-write outcomes.
-- No foreign key: deletion and recreation must retain the exclusion.
CREATE TABLE journal_template_exclusions (
    date TEXT PRIMARY KEY NOT NULL CHECK(
        length(date) = 10 AND length(CAST(date AS BLOB)) = 10
        AND date GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]'
        AND date(date, '+0 days') IS NOT NULL AND date(date, '+0 days') = date
    ),
    reason TEXT NOT NULL CHECK(reason IN ('deleted', 'cleared'))
) STRICT;

-- Only an explicit historical deletion establishes a known exclusion.
INSERT INTO journal_template_exclusions(date,reason)
SELECT date,'deleted' FROM journal_template_state WHERE outcome='deleted';

-- Independent of migration 013's first-outcome-wins trigger. This also runs
-- on cascading page deletion and participates in the deleting transaction.
CREATE TRIGGER journal_template_exclude_delete AFTER DELETE ON journals
BEGIN
    INSERT INTO journal_template_exclusions(date,reason) VALUES(OLD.date,'deleted')
    ON CONFLICT(date) DO UPDATE SET reason='deleted' WHERE reason='cleared';
END;

-- Close previous clients before upgrading. This is a conservative guard
-- against already-open writers, not full mixed-version support or protection
-- against a connection that can modify the schema or register functions.
-- SQLite resolves the connection-local function when compiling trigger
-- programs, including when recompiling statements after a schema change.
-- Guard whole tables, including REPLACE targets and cascading deletes.
-- Individual block deletions never establish a transaction-final clear.
CREATE TRIGGER schema17_journals_insert BEFORE INSERT ON journals
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;
CREATE TRIGGER schema17_journals_update BEFORE UPDATE ON journals
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;
CREATE TRIGGER schema17_journals_delete BEFORE DELETE ON journals
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;

CREATE TRIGGER schema17_pages_insert BEFORE INSERT ON pages
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;
CREATE TRIGGER schema17_pages_update BEFORE UPDATE ON pages
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;
CREATE TRIGGER schema17_pages_delete BEFORE DELETE ON pages
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;

CREATE TRIGGER schema17_blocks_insert BEFORE INSERT ON blocks
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;
CREATE TRIGGER schema17_blocks_update BEFORE UPDATE ON blocks
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;
CREATE TRIGGER schema17_blocks_delete BEFORE DELETE ON blocks
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;

CREATE TRIGGER schema17_state_insert BEFORE INSERT ON journal_template_state
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;
CREATE TRIGGER schema17_state_update BEFORE UPDATE ON journal_template_state
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;
CREATE TRIGGER schema17_state_delete BEFORE DELETE ON journal_template_state
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;

CREATE TRIGGER schema17_config_insert BEFORE INSERT ON daily_template_config
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;
CREATE TRIGGER schema17_config_update BEFORE UPDATE ON daily_template_config
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;
CREATE TRIGGER schema17_config_delete BEFORE DELETE ON daily_template_config
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;

CREATE TRIGGER schema17_exclusions_insert BEFORE INSERT ON journal_template_exclusions
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;
CREATE TRIGGER schema17_exclusions_update BEFORE UPDATE ON journal_template_exclusions
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;
CREATE TRIGGER schema17_exclusions_delete BEFORE DELETE ON journal_template_exclusions
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;

-- Retain request identities across deletion. The live block and its monotonic
-- text revision provide the content comparison without a second copy of text.
CREATE TABLE journal_template_receipts (
    request_id TEXT PRIMARY KEY NOT NULL CHECK(length(request_id)=36),
    date TEXT NOT NULL UNIQUE CHECK(length(date)=10 AND date(date,'+0 days') IS date),
    expected_page_id TEXT CHECK(expected_page_id IS NULL OR expected_page_id=page_id),
    config_revision INTEGER NOT NULL CHECK(config_revision>=0),
    kind TEXT NOT NULL CHECK(kind IN ('edit','capture')),
    node_id INTEGER CHECK(node_id BETWEEN 0 AND 4294967295),
    page_id TEXT NOT NULL CHECK(length(page_id)=36),
    block_id TEXT NOT NULL UNIQUE CHECK(length(block_id)=36),
    revision INTEGER NOT NULL CHECK(revision>=0),
    task_status TEXT CHECK(task_status IN ('todo','doing','done','cancelled')),
    stale INTEGER NOT NULL DEFAULT 0 CHECK(stale IN (0,1)),
    CHECK((kind='edit' AND node_id IS NOT NULL) OR
          (kind='capture' AND node_id IS NULL AND (task_status IS NULL OR task_status='todo')))
) STRICT;

CREATE TRIGGER schema17_receipts_insert BEFORE INSERT ON journal_template_receipts
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;
CREATE TRIGGER schema17_receipts_update BEFORE UPDATE ON journal_template_receipts
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;
CREATE TRIGGER schema17_receipts_delete BEFORE DELETE ON journal_template_receipts
WHEN graphdesk_schema17_writer() IS NOT 1
BEGIN SELECT RAISE(ABORT,'schema 17 writer required'); END;

-- Text revisions do not advance on task transitions. Remember even an ABA.
CREATE TRIGGER journal_template_receipt_task AFTER UPDATE OF task_status ON blocks
WHEN OLD.task_status IS NOT NEW.task_status
BEGIN
    UPDATE journal_template_receipts SET stale=1 WHERE block_id=OLD.id AND stale=0;
END;
