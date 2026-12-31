//! Versioned app metadata, not a second graph store.
use crate::{regular_file_exists, GraphError, Result};
use serde::{Deserialize, Serialize};
use std::{collections::HashSet, fs, io::{Read, Write}, path::Path};
use tempfile::NamedTempFile;
use uuid::Uuid;

pub(super) const FILE: &str = "graph-library.json";
pub(super) const LIMIT: usize = 100;
const MAX_BYTES: u64 = 65_536;

#[derive(Clone, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub(super) struct Entry {
    pub id: Uuid,
    pub name: String,
    // None names the fixed N1 file, never a user-provided relative path.
    pub slot: Option<Uuid>,
}

#[derive(Clone, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub(super) struct Catalog {
    version: u32,
    pub entries: Vec<Entry>,
    pub last: Option<Uuid>,
}

impl Catalog {
    pub fn new() -> Self {
        Self { version: 1, entries: Vec::new(), last: None }
    }

    fn validate(&self) -> Result<()> {
        let mut ids = HashSet::new();
        let mut slots = HashSet::new();
        let mut names = HashSet::new();
        if self.version != 1 || self.entries.len() > LIMIT
            || self.entries.iter().any(|e| {
                !ids.insert(e.id) || !slots.insert(e.slot) || !names.insert(&e.name)
                    || !valid_name(&e.name)
            })
            || self.last.is_some_and(|id| !ids.contains(&id))
        {
            return Err(GraphError::Storage);
        }
        Ok(())
    }

    pub fn load(root: &Path) -> Result<Option<Self>> {
        let path = root.join(FILE);
        if !regular_file_exists(&path)? {
            return Ok(None);
        }
        let mut bytes = Vec::new();
        fs_result(fs_result(fs::File::open(path))?.take(MAX_BYTES + 1).read_to_end(&mut bytes))?;
        if bytes.len() as u64 > MAX_BYTES {
            return Err(GraphError::Storage);
        }
        let state: Self = serde_json::from_slice(&bytes).map_err(|_| GraphError::Storage)?;
        state.validate()?;
        Ok(Some(state))
    }

    pub fn save(&self, root: &Path) -> Result<()> {
        self.validate()?;
        let path = root.join(FILE);
        regular_file_exists(&path)?;
        let bytes = serde_json::to_vec(self).map_err(|_| GraphError::Internal)?;
        if bytes.len() as u64 > MAX_BYTES {
            return Err(GraphError::Storage);
        }
        let mut temp = fs_result(NamedTempFile::new_in(root))?;
        fs_result(temp.write_all(&bytes))?;
        fs_result(temp.as_file().sync_all())?;
        // Atomic rename is the publication point; do not report rollback if a
        // later directory durability check fails. Process death != power loss.
        temp.persist(path).map_err(|_| GraphError::Storage)?;
        #[cfg(unix)]
        let _ = fs::File::open(root).and_then(|dir| dir.sync_all());
        Ok(())
    }
}

pub(super) fn valid_name(name: &str) -> bool {
    name == name.trim() && !name.is_empty() && name.chars().count() <= 80
        && !name.chars().any(char::is_control)
}

pub(super) fn fs_result<T>(result: std::io::Result<T>) -> Result<T> {
    result.map_err(|_| GraphError::Storage)
}
