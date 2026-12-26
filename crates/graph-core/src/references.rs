//! Plain [[title]] grammar: no nesting, aliases, escaping or multiline titles.
//! SQLite is authoritative; bindings are written in the same content transaction.
use rusqlite::{params, Connection, OptionalExtension};
use serde::Serialize;
use uuid::Uuid;
use crate::journal_dates::{classify_journal_date_label, JournalDateLabel};
use crate::{parse_id, title_parts, Block, Result};

#[derive(Clone, Debug, PartialEq, Eq, Serialize)]
pub struct InlineReference {
    pub source_block_id: Uuid,
    pub title_key: String,
    pub label: String,
    pub target_page_id: Option<Uuid>,
    pub target_title: Option<String>,
    #[serde(skip_serializing)]
    pub target_journal_date: Option<String>,
}

/// Byte spans and canonical keys for the same tokens used by persisted bindings.
pub fn inline_title_tokens(text: &str) -> impl Iterator<Item = (std::ops::Range<usize>, String, String)> + '_ {
    let mut cursor = 0;
    std::iter::from_fn(move || {
        loop {
            let start = cursor + text[cursor..].find("[[")?;
            let label_start = start + 2;
            let end = label_start + text[label_start..].find("]]")?;
            cursor = end + 2;
            let label = &text[label_start..end];
            if !label.contains(['[', ']', '\n', '\r']) {
                if let Ok((label, key)) = title_parts(label) {
                    return Some((start..cursor, label, key));
                }
            }
        }
    })
}

/// Deterministically replace `[[label]]` tokens whose canonical key is in
/// `replacements` with the canonical replacement title. Returns `None` when
/// the visible text is unchanged.
pub(crate) fn rewrite_inline_titles(
    text: &str,
    replacements: &std::collections::HashMap<String, String>,
) -> Option<String> {
    let mut output = String::new();
    let mut last = 0;
    let mut changed = false;
    for (span, _, key) in inline_title_tokens(text) {
        if let Some(new_title) = replacements.get(&key) {
            output.push_str(&text[last..span.start]);
            output.push_str("[[");
            output.push_str(new_title);
            output.push_str("]]");
            last = span.end;
            changed = true;
        }
    }
    if !changed { return None; }
    output.push_str(&text[last..]);
    (output != text).then_some(output)
}

pub(crate) fn labels(text: &str) -> Vec<(String, String)> {
    let mut result = std::collections::BTreeMap::new();
    for (_, label, key) in inline_title_tokens(text) {
        result.entry(key).or_insert(label);
    }
    result.into_iter().collect()
}

pub(crate) fn bindings(conn: &Connection, id: Uuid) -> Result<Vec<(String, String, Option<String>)>> {
    let mut stmt = conn.prepare("SELECT title_key,label,target_page_id FROM inline_references WHERE source_block_id=?1 ORDER BY title_key")?;
    let rows = stmt.query_map([id.to_string()], |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?)))?;
    Ok(rows.collect::<std::result::Result<_, _>>()?)
}

fn resolve_date_target(conn: &Connection, date: &str) -> Result<Option<String>> {
    if let Some(id) = conn.query_row(
        "SELECT p.id FROM journals j JOIN pages p ON p.id=j.page_id WHERE j.date=?1",
        [date], |r| r.get::<_, String>(0),
    ).optional()? {
        return Ok(Some(id));
    }
    // An ordinary page with the ISO title is never hijacked or converted.
    if conn.query_row("SELECT 1 FROM pages WHERE title_key=?1", [date], |_| Ok(())).optional()?.is_some() {
        return Ok(None);
    }
    let id = Uuid::new_v4().to_string();
    conn.execute("INSERT INTO pages(id,title,title_key) VALUES(?1,?2,?2)", params![id, date])?;
    conn.execute("INSERT INTO journals(page_id,date) VALUES(?1,?2)", params![id, date])?;
    Ok(Some(id))
}

fn resolve_label(conn: &Connection, key: &str, label: &str, retained: Option<&String>) -> Result<Option<String>> {
    match classify_journal_date_label(label) {
        JournalDateLabel::Date(date) => resolve_date_target(conn, &date),
        JournalDateLabel::InvalidDateLike => Ok(None),
        JournalDateLabel::NotDate => {
            let retained = if let Some(target) = retained {
                conn.query_row("SELECT id FROM pages WHERE id=?1", [target], |r| r.get::<_, String>(0)).optional()?
            } else { None };
            match retained {
                Some(target) => Ok(Some(target)),
                None => Ok(conn.query_row("SELECT id FROM pages WHERE title_key=?1", [key], |r| r.get::<_, String>(0)).optional()?),
            }
        }
    }
}

pub(crate) fn sync(conn: &Connection, id: Uuid, text: &str, saved: Option<&[(String, String, Option<String>)]>) -> Result<()> {
    let previous = if let Some(saved) = saved { saved.to_vec() } else { bindings(conn, id)? };
    conn.execute("DELETE FROM inline_references WHERE source_block_id=?1", [id.to_string()])?;
    for (key, label) in labels(text) {
        let retained = previous.iter().find(|r| r.0 == key).and_then(|r| r.2.as_ref());
        let target = resolve_label(conn, &key, &label, retained)?;
        conn.execute("INSERT INTO inline_references(source_block_id,title_key,label,target_page_id) VALUES (?1,?2,?3,?4)", params![id.to_string(),key,label,target])?;
    }
    Ok(())
}

pub(crate) fn resolve(conn: &Connection) -> Result<()> {
    let rows = {
        let mut stmt = conn.prepare("SELECT source_block_id,title_key,label,target_page_id FROM inline_references")?;
        let mapped = stmt.query_map([], |r| Ok((
            r.get::<_, String>(0)?, r.get::<_, String>(1)?, r.get::<_, String>(2)?, r.get::<_, Option<String>>(3)?,
        )))?;
        mapped.collect::<std::result::Result<Vec<_>, _>>()?
    };
    for (source, key, label, current) in rows {
        let target = resolve_label(conn, &key, &label, current.as_ref().filter(|_| {
            matches!(classify_journal_date_label(&label), JournalDateLabel::NotDate)
        }))?;
        if target != current {
            conn.execute(
                "UPDATE inline_references SET target_page_id=?3 WHERE source_block_id=?1 AND title_key=?2",
                params![source, key, target],
            )?;
        }
    }
    Ok(())
}

pub(crate) fn backfill(conn: &Connection) -> Result<()> {
    let blocks = {
        let mut stmt = conn.prepare("SELECT id,content FROM blocks")?;
        let rows = stmt.query_map([], |r| Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?)))?;
        rows.collect::<std::result::Result<Vec<_>, _>>()?
    };
    for (id, text) in blocks { sync(conn, parse_id(&id)?, &text, None)?; }
    Ok(())
}

impl crate::Graph {
    pub fn inline_references(&self, page: Uuid) -> Result<Vec<InlineReference>> {
        crate::require_page(&self.conn, page)?;
        let mut stmt = self.conn.prepare("SELECT r.source_block_id,r.title_key,r.label,r.target_page_id,p.title,j.date
            FROM inline_references r JOIN blocks b ON b.id=r.source_block_id LEFT JOIN pages p ON p.id=r.target_page_id
            LEFT JOIN journals j ON j.page_id=r.target_page_id
            WHERE b.page_id=?1 ORDER BY r.source_block_id,r.title_key")?;
        let rows = stmt.query_map([page.to_string()], |r| Ok((r.get::<_, String>(0)?,r.get(1)?,r.get(2)?,r.get::<_, Option<String>>(3)?,r.get(4)?,r.get(5)?)))?;
        rows.map(|r| {
            let (id, key, label, target, title, journal_date) = r?;
            Ok(InlineReference {
                source_block_id: parse_id(&id)?, title_key: key, label,
                target_page_id: target.map(|t| parse_id(&t)).transpose()?,
                target_title: title, target_journal_date: journal_date,
            })
        }).collect()
    }

    /// Disclosure hint only: avoid materializing source text on collapsed days.
    pub fn has_external_links_to(&self, page: Uuid) -> Result<bool> {
        crate::require_page(&self.conn, page)?;
        Ok(self.conn.query_row("SELECT EXISTS(
            SELECT 1 FROM page_references r JOIN blocks b ON b.id=r.source_block_id
            WHERE r.target_page_id=?1 AND b.page_id<>?1
            UNION ALL SELECT 1 FROM inline_references r JOIN blocks b ON b.id=r.source_block_id
            WHERE r.target_page_id=?1 AND b.page_id<>?1)", [page.to_string()], |r| r.get(0))?)
    }

    pub fn incoming_links(&self, page: Uuid) -> Result<Vec<Block>> {
        crate::require_page(&self.conn, page)?;
        let mut stmt = self.conn.prepare("SELECT b.id,b.page_id,b.parent_id,b.position,b.content,b.task_status FROM blocks b
            WHERE b.id IN (SELECT source_block_id FROM page_references WHERE target_page_id=?1
            UNION SELECT source_block_id FROM inline_references WHERE target_page_id=?1) ORDER BY b.page_id,b.position,b.id")?;
        let rows = stmt.query_map([page.to_string()], crate::read_block)?;
        rows.map(|r| crate::decode_block(r?)).collect()
    }
}
