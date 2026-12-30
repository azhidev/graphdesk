-- Presentation metadata uses block_properties and optional template node JSON.
-- Guard older already-open clients which would ignore and then drop the new fields.
ALTER TABLE daily_template_config ADD COLUMN presentation_revision INTEGER NOT NULL DEFAULT 0 CHECK(presentation_revision>=0);
UPDATE daily_template_config SET presentation_revision=revision;
CREATE TRIGGER daily_template_require_presentation_writer BEFORE UPDATE ON daily_template_config
WHEN NEW.presentation_revision != NEW.revision OR NEW.presentation_revision <= OLD.presentation_revision
BEGIN
    SELECT RAISE(ABORT,'daily template configuration requires current writer');
END;

-- Do not allow old first-write code to seed a styled template without metadata.
-- Deletion markers from the existing migration-013 trigger are unaffected.
ALTER TABLE journal_template_state ADD COLUMN template_writer INTEGER NOT NULL DEFAULT 0 CHECK(template_writer IN (0,15));
CREATE TRIGGER journal_template_require_presentation_writer BEFORE INSERT ON journal_template_state
WHEN NEW.outcome IN ('applied','skipped') AND NEW.template_writer != 15
    AND NOT EXISTS(SELECT 1 FROM journal_template_state WHERE date=NEW.date)
BEGIN
    SELECT RAISE(ABORT,'journal template initialization requires current writer');
END;
