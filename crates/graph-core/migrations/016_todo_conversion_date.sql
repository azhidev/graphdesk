-- Additive nullable canonical civil date; legacy rows remain NULL, no backfill.
ALTER TABLE blocks ADD COLUMN todo_conversion_date TEXT;
