//! Versioned logical Sync payloads. Storage and cryptography are separate:
//! decode only plaintext obtained from authenticated decryption, and bind the
//! inner IDs to the independently verified outer envelope. This module does
//! not enable enrollment, expose a writer, or accept an arbitrary SQL change.
use crate::{canonical_page_title, classify_journal_date_label, Error, JournalDateLabel, Result};
use serde::{Deserialize, Deserializer, Serialize};
use uuid::Uuid;

const VERSION: u32 = 1;
const TEXT_LIMIT: usize = 4096;
const MAX_PAYLOAD: usize = 64 * 1024;

/// The first deliberately narrow domain operation. Causal parent is an event
/// UUID, never a local SQLite revision or the transport cursor.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct BlockTextMutation {
    pub id: Uuid,
    pub graph: Uuid,
    pub page: Uuid,
    pub block: Uuid,
    #[serde(deserialize_with = "explicit_parent")]
    pub parent: Option<Uuid>,
    pub before: String,
    pub after: String,
}

fn explicit_parent<'de, D: Deserializer<'de>>(d: D) -> std::result::Result<Option<Uuid>, D::Error> {
    Option::<Uuid>::deserialize(d)
}

#[derive(Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
struct Payload {
    version: u32,
    mutation: Mutation,
}

#[derive(Serialize, Deserialize)]
#[serde(tag = "kind", content = "value", deny_unknown_fields)]
enum Mutation {
    #[serde(rename = "block_text")]
    BlockText(BlockTextMutation),
    #[serde(rename = "create_page")]
    CreatePage(CreatePageMutation),
}

impl BlockTextMutation {
    /// Reference-bearing text is intentionally unsupported until durable
    /// bindings and implicit Journal creation can be represented losslessly.
    pub fn validate(&self) -> Result<()> {
        if [self.id, self.graph, self.page, self.block].iter().any(Uuid::is_nil)
            || self.parent.is_some_and(|p| p.is_nil() || p == self.id)
            || self.before == self.after
            || [&self.before, &self.after].iter().any(|text| {
                text.len() > TEXT_LIMIT || text.contains("[[") || text.contains('\0')
            })
        {
            return Err(Error::Invalid("unsupported block text mutation".into()));
        }
        Ok(())
    }

    /// Stable versioned representation to seal. Exact encrypted bytes, rather
    /// than re-serialization, must be retained for retries.
    pub fn encode(&self) -> Result<Vec<u8>> {
        self.validate()?;
        Mutation::BlockText(self.clone()).encode()
    }

    pub fn decode_authenticated(bytes: &[u8], graph: [u8; 16], event: [u8; 16]) -> Result<Self> {
        match Mutation::decode_authenticated(bytes, graph, event)? {
            Mutation::BlockText(change) => Ok(change),
            _ => Err(Error::Invalid("expected block_text".into())),
        }
    }
}

/// One ordinary page and its first root. Both rows are born in the same
/// second, with updated_at equal to created_at. No receiver clock or defaults.
#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct CreatePageMutation {
    pub id: Uuid,
    pub graph: Uuid,
    pub page: Uuid,
    pub block: Uuid,
    #[serde(deserialize_with = "explicit_parent")]
    pub parent: Option<Uuid>,
    pub title: String,
    pub content: String,
    pub created_at: i64,
}

impl CreatePageMutation {
    pub fn validate(&self) -> Result<()> {
        let ids = [self.id, self.graph, self.page, self.block];
        if ids.iter().enumerate().any(|(i, id)| id.is_nil() || ids[..i].contains(id))
            || self.parent.is_some_and(|p| p.is_nil() || ids.contains(&p))
            || !(1..=253_402_300_799).contains(&self.created_at) // Unix seconds through 9999
            || self.title.len() > TEXT_LIMIT || self.title.contains(['/', '\0'])
            || canonical_page_title(&self.title)?.0 != self.title
            || classify_journal_date_label(&self.title) != JournalDateLabel::NotDate
            || self.content.len() > TEXT_LIMIT || self.content.contains("[[") || self.content.contains('\0')
        {
            return Err(Error::Invalid("unsupported create_page mutation".into()));
        }
        Ok(())
    }

    pub fn encode(&self) -> Result<Vec<u8>> {
        self.validate()?;
        Mutation::CreatePage(self.clone()).encode()
    }

    pub fn decode_authenticated(bytes: &[u8], graph: [u8; 16], event: [u8; 16]) -> Result<Self> {
        match Mutation::decode_authenticated(bytes, graph, event)? {
            Mutation::CreatePage(change) => Ok(change),
            _ => Err(Error::Invalid("expected create_page".into())),
        }
    }
}

impl Mutation {
    fn encode(self) -> Result<Vec<u8>> {
        let bytes = serde_json::to_vec(&Payload {
            version: VERSION,
            mutation: self,
        }).map_err(|_| Error::Invalid("invalid Sync payload".into()))?;
        if bytes.len() > MAX_PAYLOAD {
            return Err(Error::Invalid("Sync payload too large".into()));
        }
        Ok(bytes)
    }

    /// Caller must already have authenticated the encrypted envelope and
    /// selected its keys from trusted membership. Reject unknown versions,
    /// kinds, fields, duplicate fields and mismatched authenticated identity.
    fn decode_authenticated(bytes: &[u8], graph: [u8; 16], event: [u8; 16]) -> Result<Self> {
        if bytes.is_empty() || bytes.len() > MAX_PAYLOAD {
            return Err(Error::Invalid("Sync payload size".into()));
        }
        let payload: Payload = serde_json::from_slice(bytes)
            .map_err(|_| Error::Invalid("invalid Sync payload".into()))?;
        if payload.version != VERSION {
            return Err(Error::Invalid("unsupported Sync payload version".into()));
        }
        let (inner_graph, id) = match &payload.mutation {
            Self::BlockText(change) => {
                change.validate()?;
                (change.graph, change.id)
            }
            Self::CreatePage(change) => {
                // Reject alternate serde struct encodings (including positional arrays).
                if change.encode()? != bytes {
                    return Err(Error::Invalid("noncanonical create_page payload".into()));
                }
                (change.graph, change.id)
            }
        };
        if *inner_graph.as_bytes() != graph || *id.as_bytes() != event {
            return Err(Error::Conflict("Sync envelope identity mismatch".into()));
        }
        Ok(payload.mutation)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn fixture() -> BlockTextMutation {
        BlockTextMutation {
            id: Uuid::new_v4(), graph: Uuid::new_v4(), page: Uuid::new_v4(),
            block: Uuid::new_v4(), parent: None,
            before: "a".into(), after: "متن فارسی · English".into(),
        }
    }

    #[test]
    fn typed_payload_roundtrip_and_authenticated_scope() {
        let c = fixture();
        let data = c.encode().unwrap();
        assert_eq!(BlockTextMutation::decode_authenticated(&data, *c.graph.as_bytes(), *c.id.as_bytes()).unwrap(), c);
        assert!(BlockTextMutation::decode_authenticated(&data, *Uuid::new_v4().as_bytes(), *c.id.as_bytes()).is_err());
        assert!(BlockTextMutation::decode_authenticated(&data, *c.graph.as_bytes(), *Uuid::new_v4().as_bytes()).is_err());
        let mut next = c.clone();
        next.id = Uuid::new_v4();
        next.parent = Some(c.id);
        assert_eq!(BlockTextMutation::decode_authenticated(&next.encode().unwrap(), *next.graph.as_bytes(), *next.id.as_bytes()).unwrap(), next);
    }

    #[test]
    fn typed_payload_rejects_unknown_duplicate_missing_and_trailing_fields() {
        let c = fixture();
        let raw = String::from_utf8(c.encode().unwrap()).unwrap();
        let cases = [
            raw.replace("\"version\":1", "\"version\":2"),
            raw.replace("\"version\":1", "\"version\":1,\"version\":1"),
            raw.replace("\"block_text\"", "\"unknown\""),
            raw.replace("\"parent\":null,", ""),
            raw.replace("\"parent\":null", "\"parent\":null,\"parent\":null"),
            raw.replace("\"parent\":null", "\"parent\":null,\"unexpected\":1"),
            format!("{raw} null"),
        ];
        for data in cases {
            assert_ne!(data, raw);
            assert!(BlockTextMutation::decode_authenticated(data.as_bytes(), *c.graph.as_bytes(), *c.id.as_bytes()).is_err());
        }
        assert!(BlockTextMutation::decode_authenticated(&vec![b' '; MAX_PAYLOAD + 1], *c.graph.as_bytes(), *c.id.as_bytes()).is_err());
    }

    #[test]
    fn typed_payload_rejects_unsupported_or_noop_domain_operations() {
        let c = fixture();
        let mut bad = c.clone(); bad.parent = Some(c.id); assert!(bad.encode().is_err());
        let mut bad = c.clone(); bad.block = Uuid::nil(); assert!(bad.encode().is_err());
        let mut bad = c.clone(); bad.after = bad.before.clone(); assert!(bad.encode().is_err());
        let mut bad = c.clone(); bad.after = "[[2027-01-01]]".into(); assert!(bad.encode().is_err());
        let mut bad = c.clone(); bad.after = "آ".repeat(TEXT_LIMIT / 2 + 1); assert!(bad.encode().is_err());
        let mut bad = c.clone(); bad.after = "a\0b".into(); assert!(bad.encode().is_err());
        let mut boundary = c; boundary.after = "آ".repeat(TEXT_LIMIT / 2);
        assert!(boundary.encode().is_ok());
    }

    fn create_fixture() -> CreatePageMutation {
        let c = fixture();
        CreatePageMutation {
            id: c.id, graph: c.graph, page: c.page, block: c.block, parent: None,
            title: "Café · برنامه".into(), content: c.after, created_at: 1_680_000_123,
        }
    }

    #[test]
    fn create_requires_canonical_bounded_ordinary_title_and_reference_free_root() {
        let c = create_fixture();
        for title in ["", " ", " padded", "Cafe\u{301}", "a/b", "a/", "a\0b", "[[a]]",
            "2027-01-01", "2027-02-29", "۲۰۲۶-۱۲-۲۷", "۶ دی ۱۴۰۵ ه.ش", "Dey 32, 1405"] {
            let bad = CreatePageMutation { title: title.into(), ..c.clone() };
            assert!(bad.encode().is_err(), "{title}");
        }
        for content in ["[[other]]".into(), "[[2027-01-01]]".into(), "x\0y".into(), "آ".repeat(2049)] {
            assert!(CreatePageMutation { content, ..c.clone() }.encode().is_err());
        }
        for bad in [
            CreatePageMutation { page: c.block, ..c.clone() },
            CreatePageMutation { block: Uuid::nil(), ..c.clone() },
            CreatePageMutation { parent: Some(c.id), ..c.clone() },
            CreatePageMutation { title: "x".repeat(TEXT_LIMIT + 1), ..c.clone() },
            CreatePageMutation { created_at: 0, ..c.clone() },
            CreatePageMutation { created_at: i64::MAX, ..c.clone() },
        ] {
            assert!(bad.encode().is_err());
        }
    }

    #[test]
    fn create_strict_shape_scope_and_block_text_wire_compatibility() {
        let c = create_fixture();
        let data = c.encode().unwrap();
        let graph = *c.graph.as_bytes();
        let event = *c.id.as_bytes();
        let decode = |bytes| CreatePageMutation::decode_authenticated(bytes, graph, event);
        assert_eq!(decode(&data).unwrap(), c);
        assert!(CreatePageMutation::decode_authenticated(&data, [3; 16], event).is_err());
        assert!(CreatePageMutation::decode_authenticated(&data, graph, [3; 16]).is_err());
        assert!(BlockTextMutation::decode_authenticated(&data, graph, event).is_err());
        let raw = String::from_utf8(data.clone()).unwrap();
        for bad in [
            raw.replace("\"version\":1", "\"version\":2"),
            raw.replace("create_page", "unknown"),
            raw.replace("\"parent\":null,", ""),
            raw.replace("\"title\":", "\"title\":\"a\",\"title\":"),
            raw.replace("\"title\":", "\"task_status\":null,\"title\":"),
            raw.replace("1680000123", "1.5"),
            raw.replace(&c.title, " padded "),
            format!("{raw} null"),
        ] {
            assert_ne!(bad, raw);
            assert!(CreatePageMutation::decode_authenticated(bad.as_bytes(), graph, event).is_err());
        }
        let text = fixture();
        let expected = format!(
            r#"{{"version":1,"mutation":{{"kind":"block_text","value":{{"id":"{}","graph":"{}","page":"{}","block":"{}","parent":null,"before":"a","after":"متن فارسی · English"}}}}}}"#,
            text.id, text.graph, text.page, text.block);
        assert_eq!(text.encode().unwrap(), expected.as_bytes());
        assert!(CreatePageMutation::decode_authenticated(expected.as_bytes(), *text.graph.as_bytes(), *text.id.as_bytes()).is_err());
    }
}
