-- Graph-local postings shared by both search modes. No stored text copies.
CREATE VIRTUAL TABLE pages_trigram USING fts5(text, content='', contentless_delete=1, tokenize='trigram');
CREATE VIRTUAL TABLE blocks_trigram USING fts5(text, content='', contentless_delete=1, tokenize='trigram');
INSERT INTO pages_trigram(rowid,text) SELECT rowid,persian_normalize(title) FROM pages;
INSERT INTO blocks_trigram(rowid,text) SELECT rowid,persian_normalize(content) FROM blocks;
CREATE TRIGGER pages_trigram_insert AFTER INSERT ON pages BEGIN
    INSERT INTO pages_trigram(rowid,text) VALUES(NEW.rowid,persian_normalize(NEW.title));
END;
CREATE TRIGGER pages_trigram_delete AFTER DELETE ON pages BEGIN
    DELETE FROM pages_trigram WHERE rowid=OLD.rowid;
END;
CREATE TRIGGER pages_trigram_update AFTER UPDATE OF title ON pages WHEN OLD.title IS NOT NEW.title BEGIN
    DELETE FROM pages_trigram WHERE rowid=OLD.rowid;
    INSERT INTO pages_trigram(rowid,text) VALUES(NEW.rowid,persian_normalize(NEW.title));
END;
CREATE TRIGGER blocks_trigram_insert AFTER INSERT ON blocks BEGIN
    INSERT INTO blocks_trigram(rowid,text) VALUES(NEW.rowid,persian_normalize(NEW.content));
END;
CREATE TRIGGER blocks_trigram_delete AFTER DELETE ON blocks BEGIN
    DELETE FROM blocks_trigram WHERE rowid=OLD.rowid;
END;
CREATE TRIGGER blocks_trigram_update AFTER UPDATE OF content ON blocks WHEN OLD.content IS NOT NEW.content BEGIN
    DELETE FROM blocks_trigram WHERE rowid=OLD.rowid;
    INSERT INTO blocks_trigram(rowid,text) VALUES(NEW.rowid,persian_normalize(NEW.content));
END;
