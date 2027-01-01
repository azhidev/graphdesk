//! Versioned logical Sync payloads. Storage and cryptography are separate:
//! decode only plaintext obtained from authenticated decryption, and bind the
//! inner IDs to the independently verified outer envelope. This module does
//! not enable enrollment, expose a writer, or accept an arbitrary SQL change.
use crate::{Error, Result};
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
        let bytes = serde_json::to_vec(&Payload {
            version: VERSION,
            mutation: Mutation::BlockText(self.clone()),
        }).map_err(|_| Error::Invalid("invalid Sync payload".into()))?;
        if bytes.len() > MAX_PAYLOAD {
            return Err(Error::Invalid("Sync payload too large".into()));
        }
        Ok(bytes)
    }

    /// Caller must already have authenticated the encrypted envelope and
    /// selected its keys from trusted membership. Reject unknown versions,
    /// kinds, fields, duplicate fields and mismatched authenticated identity.
    pub fn decode_authenticated(bytes: &[u8], graph: [u8; 16], event: [u8; 16]) -> Result<Self> {
        if bytes.is_empty() || bytes.len() > MAX_PAYLOAD {
            return Err(Error::Invalid("Sync payload size".into()));
        }
        let payload: Payload = serde_json::from_slice(bytes)
            .map_err(|_| Error::Invalid("invalid Sync payload".into()))?;
        if payload.version != VERSION {
            return Err(Error::Invalid("unsupported Sync payload version".into()));
        }
        let Mutation::BlockText(change) = payload.mutation;
        change.validate()?;
        if *change.graph.as_bytes() != graph || *change.id.as_bytes() != event {
            return Err(Error::Conflict("Sync envelope identity mismatch".into()));
        }
        Ok(change)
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
}
