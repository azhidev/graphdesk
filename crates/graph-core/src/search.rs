use rusqlite::{functions::FunctionFlags, Connection};
use std::collections::HashSet;
use unicode_normalization::UnicodeNormalization;
use crate::{Graph, Result, SearchHit};

/// Search-only normalization. ZWNJ is a token boundary, never word joining.
pub fn normalize_persian(text: &str) -> String {
    text.chars().map(|c| match c {
        'ي' => 'ی', 'ك' => 'ک', '\u{200c}' => ' ',
        '۰'..='۹' => char::from_u32('0' as u32 + c as u32 - '۰' as u32).unwrap(),
        '٠'..='٩' => char::from_u32('0' as u32 + c as u32 - '٠' as u32).unwrap(),
        other => other,
    }).collect::<String>().nfc().collect()
}

pub(crate) fn register(conn: &Connection) -> Result<()> {
    conn.create_scalar_function("persian_normalize", 1,
        FunctionFlags::SQLITE_UTF8 | FunctionFlags::SQLITE_DETERMINISTIC | FunctionFlags::SQLITE_INNOCUOUS,
        |ctx| Ok(normalize_persian(&ctx.get::<String>(0)?)))?;
    conn.create_scalar_function("search_fold", 2,
        FunctionFlags::SQLITE_UTF8 | FunctionFlags::SQLITE_DETERMINISTIC | FunctionFlags::SQLITE_INNOCUOUS,
        |ctx| Ok(fold(&ctx.get::<String>(0)?, ctx.get::<bool>(1)?)))?;
    Ok(())
}

fn fold(text: &str, persian: bool) -> String {
    let source = if persian { normalize_persian(text) } else { text.nfc().collect() };
    source.to_lowercase().nfc().collect()
}
fn phrase(text: &str) -> String { format!("\"{}\"", text.replace('"', "\"\"")) }

impl Graph {
    /// Ranked phrase matches for the mobile picker. Keep the original script
    /// in previews and bound both the number and size of strings leaving SQL.
    pub fn block_previews(&self, phrase: &str) -> Result<Vec<SearchHit>> {
        let normalized = normalize_persian(phrase.trim());
        if normalized.trim().is_empty() { return Ok(Vec::new()); }
        let query = format!("\"{}\"", normalized.replace('"', "\"\""));
        let mut stmt = self.conn.prepare(
            "SELECT b.id,b.page_id,substr(b.content,max(1,
                instr(lower(blocks_persian_fts.content),lower(?2))-48),240)
             FROM blocks_persian_fts JOIN blocks b ON b.rowid=blocks_persian_fts.rowid
             WHERE blocks_persian_fts MATCH ?1 ORDER BY rank,b.id LIMIT 100")?;
        let rows = stmt.query_map([query, normalized], |r| Ok((r.get::<_, String>(0)?,
            r.get::<_, String>(1)?, r.get::<_, String>(2)?)))?;
        rows.map(|row| {
            let (id, page, text) = row?;
            Ok(SearchHit { id: crate::parse_id(&id)?, page_id: crate::parse_id(&page)?, kind: "block".into(), text })
        }).collect()
    }

    /// Desktop search. Existing phrase callers retain their original contract.
    pub fn search_partial(&self, text: &str, persian: bool) -> Result<Vec<SearchHit>> {
        // Limit MATCH expression size (including common pasted prose).
        let text = text.trim();
        if text.is_empty() || text.len() > 1024 || text.contains('\0') { return Ok(vec![]); }
        let needle = fold(text, persian);
        if needle.trim().is_empty() { return Ok(vec![]); }
        let words = needle.chars().any(char::is_alphanumeric) && needle.chars().all(|c|
            c.is_alphanumeric() || c.is_whitespace() || c == '\u{200c}' || unicode_normalization::char::is_combining_mark(c));
        let exact = phrase(&needle);
        let prefix = format!("{exact}*"); // only the last token in a phrase is a prefix
        let grams = fold(text, true);
        let substring = phrase(&grams);
        let use_grams = grams.chars().nth(2).is_some();
        let mut hits = Vec::new();
        for page in [true, false] {
            let (table, column, page_id, tokens, trigram, kind) = if page {
                ("pages", "title", "id", if persian { "pages_persian_fts" } else { "pages_fts" }, "pages_trigram", "page")
            } else {
                ("blocks", "content", "page_id", if persian { "blocks_persian_fts" } else { "blocks_fts" }, "blocks_trigram", "block")
            };
            let mut seen = HashSet::new();
            let mut read = |sql: &str, bindings: &[&dyn rusqlite::ToSql], tier| -> Result<()> {
                if seen.len() == 100 { return Ok(()); }
                let mut stmt = self.conn.prepare_cached(sql)?;
                let mut rows = stmt.query(bindings)?;
                while seen.len() < 100 {
                    let Some(row) = rows.next()? else { break };
                    let id = crate::parse_id(&row.get::<_, String>(0)?)?;
                    if seen.insert(id) {
                        hits.push((tier, SearchHit { id, page_id: crate::parse_id(&row.get::<_, String>(1)?)?, kind:kind.into(), text:row.get(2)? }));
                    }
                }
                Ok(())
            };
            if page {
                read("SELECT id,id,title FROM pages WHERE title_key=?1", &[&fold(text, false)], 0)?;
                if persian && use_grams {
                    read("SELECT t.id,t.id,t.title FROM pages_trigram JOIN pages t ON t.rowid=pages_trigram.rowid
                        WHERE pages_trigram MATCH ?1 AND search_fold(t.title,1)=?2 ORDER BY pages_trigram.rowid LIMIT 100",
                        &[&substring, &needle], 0)?;
                }
            }
            if words {
                let rank = format!("SELECT t.id,t.{page_id},t.{column} FROM {tokens} JOIN {table} t ON t.rowid={tokens}.rowid
                    WHERE {tokens} MATCH ?1 ORDER BY rank,{tokens}.rowid LIMIT 200");
                read(&rank, &[&exact], 1)?;
                read(&rank, &[&prefix], 2)?;
            }
            if use_grams {
                // The normalized index is also a candidate superset for original
                // mode. Recheck original/normalized literal spelling as requested;
                // LIKE wildcard syntax is never used. Only postings hits are read.
                let sql = format!("SELECT t.id,t.{page_id},t.{column}
                    FROM {trigram} JOIN {table} t ON t.rowid={trigram}.rowid
                    WHERE {trigram} MATCH ?1 AND instr(search_fold(t.{column},?3),?2)>0
                    ORDER BY {trigram}.rowid LIMIT 200");
                // Word-prefix results already come from the token index; literal
                // punctuation and scripts without token boundaries can still match.
                read(&sql, &[&substring, &needle, &persian], 3)?;
            }
        }
        hits.sort_by_key(|(tier, _)| *tier); // stable: page before block at equal tier
        Ok(hits.into_iter().map(|(_, hit)| hit).collect())
    }

    pub fn search_mode(&self, text: &str, persian: bool) -> Result<Vec<SearchHit>> {
        if !persian { return self.search(text); }
        let normalized = normalize_persian(text);
        if normalized.trim().is_empty() { return Ok(vec![]); }
        let query = format!("\"{}\"", normalized.replace('"', "\"\""));
        let mut hits = Vec::new();
        for (sql, kind) in [
            ("SELECT p.id,p.id,p.title FROM pages_persian_fts JOIN pages p ON p.rowid=pages_persian_fts.rowid WHERE pages_persian_fts MATCH ?1 ORDER BY rank LIMIT 100", "page"),
            ("SELECT b.id,b.page_id,b.content FROM blocks_persian_fts JOIN blocks b ON b.rowid=blocks_persian_fts.rowid WHERE blocks_persian_fts MATCH ?1 ORDER BY rank LIMIT 100", "block"),
        ] {
            let mut stmt = self.conn.prepare(sql)?;
            let rows = stmt.query_map([&query], |r| Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?, r.get::<_, String>(2)?)))?;
            for row in rows {
                let (id, page_id, text) = row?;
                hits.push(SearchHit { id: crate::parse_id(&id)?, page_id: crate::parse_id(&page_id)?, kind: kind.into(), text });
            }
        }
        Ok(hits)
    }

    /// Rebuild from canonical data, not FTS5's retained normalized content.
    pub fn rebuild_persian_search(&mut self) -> Result<()> {
        let tx = self.conn.transaction_with_behavior(rusqlite::TransactionBehavior::Immediate)?;
        tx.execute_batch("DELETE FROM pages_persian_fts; DELETE FROM blocks_persian_fts;
            INSERT INTO pages_persian_fts(rowid,title) SELECT rowid,persian_normalize(title) FROM pages;
            INSERT INTO blocks_persian_fts(rowid,content) SELECT rowid,persian_normalize(content) FROM blocks;")?;
        tx.commit()?;
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn partial_search_ranks_deduplicates_and_preserves_unicode() -> Result<()> {
        let mut g = Graph::in_memory()?;
        let exact = g.create_page("Graph")?;
        let suffix = g.create_page("GraphDesk")?;
        let word = g.create_block(exact.id, None, "A graph here")?;
        let prefix = g.create_block(exact.id, None, "graphology")?;
        let infix = g.create_block(exact.id, None, "Paragraph")?;
        let unicode = g.create_block(exact.id, None, "مطالعه و برنامه‌ريزي كتاب Development Cafe\u{301} C++")?;
        let ids = |q, p| -> Result<Vec<_>> { Ok(g.search_partial(q,p)?.into_iter().map(|h| h.id).collect()) };
        assert_eq!(ids("gRaPh",false)?, vec![exact.id,word.id,suffix.id,prefix.id,infix.id]);
        assert_eq!(ids("a graph",false)?, vec![word.id]);
        assert_eq!(ids("desk",false)?, vec![suffix.id]);
        for q in ["velop","ment","مطال","CAFÉ","C++"] { assert_eq!(ids(q,false)?, vec![unicode.id], "{q}"); }
        for q in ["ریزی","برنامه ریزی","برنامه‌ریزی","کتاب Develop","ریزی کتاب"] { assert_eq!(ids(q,true)?, vec![unicode.id], "{q}"); }
        assert_eq!(g.search_partial("کتاب",true)?[0].text, unicode.content);
        assert!(ids("کتاب",false)?.is_empty());
        assert!(ids("de",false)?.contains(&unicode.id));
        assert!(ids("ve",false)?.is_empty()); // no unindexed short infix
        for q in ["", "*", "\" OR *", "nonexistent", "C--"] { assert!(ids(q,false)?.is_empty(), "{q}"); }
        assert!(Graph::in_memory()?.search_partial("velop",true)?.is_empty());
        g.update_block(unicode.id,"replacement_100%")?;
        assert!(g.search_partial("velop",false)?.is_empty());
        assert_eq!(g.search_partial("100%",false)?[0].id,unicode.id);
        g.rename_page(suffix.id,"Renamed")?;
        assert!(g.search_partial("desk",false)?.is_empty());
        g.delete_page(exact.id)?;
        assert!(g.search_partial("100%",false)?.is_empty());
        Ok(())
    }

    #[test]
    fn partial_search_v12_migration_rolls_back_and_backfills_v10() -> Result<()> {
        let mut conn = Connection::open_in_memory()?;
        register(&conn)?;
        conn.execute_batch("CREATE TABLE schema_migrations(version INTEGER PRIMARY KEY,name TEXT NOT NULL,source TEXT NOT NULL,applied_at INTEGER NOT NULL DEFAULT(unixepoch())) STRICT;")?;
        for (i,(name,sql)) in crate::migrations::MIGRATIONS.iter().take(10).enumerate() {
            conn.execute_batch(sql)?;
            conn.execute("INSERT INTO schema_migrations(version,name,source) VALUES(?1,?2,?3)",rusqlite::params![i as i64+1,name,sql])?;
        }
        let id = uuid::Uuid::new_v4();
        conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,'GraphDesk','graphdesk')",[id.to_string()])?;
        conn.execute_batch("CREATE TABLE blocks_trigram(conflict TEXT)")?;
        assert!(crate::migrations::migrate(&mut conn).is_err());
        assert_eq!(conn.query_row("SELECT max(version) FROM schema_migrations",[],|r|r.get::<_,i64>(0))?,10);
        assert!(!conn.prepare("SELECT 1 FROM sqlite_schema WHERE name='pages_trigram'")?.exists([])?);
        conn.execute_batch("DROP TABLE blocks_trigram")?;
        crate::migrations::migrate(&mut conn)?;
        let g = Graph { conn };
        assert_eq!(g.search_partial("desk",false)?[0].id,id);
        Ok(())
    }

    #[test]
    #[ignore = "developer-only benchmark on a copy of the 5,000-block fixture"]
    fn partial_search_fixture_benchmark() -> Result<()> {
        use std::time::Instant;
        let dir = tempfile::tempdir()?;
        let file = dir.path().join("synthetic.sqlite3");
        let fixture = std::path::Path::new(env!("CARGO_MANIFEST_DIR"))
            .join("../../test-artifacts/benchmark-large-graphs/graphdesk-5000-blocks.sqlite3");
        std::fs::copy(fixture,&file)?;
        let before = std::fs::metadata(&file)?.len();
        let start = Instant::now();
        let graph = Graph::open(&file)?;
        let upgrade = start.elapsed();
        let (pages,blocks): (i64,i64) = graph.conn.query_row("SELECT (SELECT count(*) FROM pages),(SELECT count(*) FROM blocks)",[],|r|Ok((r.get(0)?,r.get(1)?)))?;
        let bytes: i64 = graph.conn.query_row("SELECT coalesce(sum(pgsize),0) FROM dbstat WHERE name GLOB 'pages_trigram*' OR name GLOB 'blocks_trigram*'",[],|r|r.get(0))?;
        println!("pages={pages}, blocks={blocks}, fixture bytes={before}, trigram object bytes={bytes}, fixture upgrade {upgrade:?}");
        drop(graph);
        for (label,query,persian) in [("exact","review",false),("prefix","chec",false),("infix","isions",false),("Persian infix","ریزی",true),("short","e",false)] {
            for partial in [false,true] {
                let graph = Graph::open(&file)?;
                let search = || if partial { graph.search_partial(query,persian) } else { graph.search_mode(query,persian) };
                let start = Instant::now(); let count = search()?.len(); let first = start.elapsed();
                let mut times = Vec::new();
                for _ in 0..60 { let start = Instant::now(); std::hint::black_box(search()?); times.push(start.elapsed()); }
                times.sort();
                println!("{label:13} {partial} hits={count:3} first={first:?} warm median={:?} p95={:?}",times[29],times[56]);
            }
        }
        Ok(())
    }
}
