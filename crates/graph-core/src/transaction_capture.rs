//! Internal pre/post transaction hook. No production capture or enrollment.
//!
//! The hooks run under the same immediate SQLite transaction as the domain
//! writer, before mutation and after its canonical side effects, but before
//! commit. On any failure the transaction rolls back normally. Implementations
//! must not commit, use a second connection, or perform network/IO.
//!
//! This is an opt-in boundary for two writer families; adding it does not
//! constitute coverage of all Core writers. NoCapture keeps existing callers
//! unchanged until a reviewed production capture and writer fence exist.
use crate::Result;
use rusqlite::Transaction;

pub(crate) trait TransactionCapture {
    fn before(&mut self, tx: &Transaction<'_>) -> Result<()>;
    fn after(&mut self, tx: &Transaction<'_>) -> Result<()>;
}

pub(crate) struct NoCapture;

impl TransactionCapture for NoCapture {
    fn before(&mut self, _: &Transaction<'_>) -> Result<()> { Ok(()) }
    fn after(&mut self, _: &Transaction<'_>) -> Result<()> { Ok(()) }
}
