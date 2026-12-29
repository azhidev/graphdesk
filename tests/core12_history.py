#!/usr/bin/env python3
"""Build historical cores, seed disposable v11 backups, and exercise v12 via GraphLibrary."""

from collections import Counter
from contextlib import closing
import hashlib
import os
from pathlib import Path
import shutil
import sqlite3
import subprocess
import tarfile
import tempfile


ROOT = Path(__file__).resolve().parents[1]
HISTORY = (
    ("b6de9c8d072821cfd12c56bc9cce4633ea19d981", False, 2),  # no first-note TODO flag in private schema 2
    ("e4c62c020fd9ae925181448629fedb8c4f73962b", True, 3),
)
GRAPH = "graphdesk-foundation.sqlite3"


def command(*args, **kwargs):
    subprocess.run(args, cwd=ROOT, check=True, **kwargs)


def sql(db):
    # All callers have already stopped the writer. Refuse an incomplete copy;
    # immutable read-only avoids creating sidecars on an untouched WAL-mode file.
    assert not db.with_name(db.name + "-wal").exists(), db.name
    assert not db.with_name(db.name + "-journal").exists(), db.name
    return closing(sqlite3.connect(db.as_uri() + "?mode=ro&immutable=1", uri=True))


def quote(name):
    return '"' + name.replace('"', '""') + '"'


def compare(original, upgraded, graph, *, historical=False, recovery_version=None):
    with sql(original) as before, sql(upgraded) as after:
        tables = before.execute("SELECT name FROM sqlite_schema WHERE type='table'").fetchall()
        for (table,) in tables:
            fields = ",".join(quote(row[1]) for row in before.execute(f"PRAGMA table_info({quote(table)})"))
            where = " WHERE version <= 11" if table == "schema_migrations" else ""
            query = f"SELECT {fields} FROM {quote(table)}{where}"
            assert Counter(before.execute(query)) == Counter(after.execute(query)), table
        if graph:
            assert before.execute("SELECT max(version) FROM schema_migrations").fetchone() == (11,)
            if historical:
                assert after.execute("SELECT max(version) FROM schema_migrations").fetchone() == (11,)
            else:
                assert after.execute("SELECT version,name FROM schema_migrations ORDER BY version DESC LIMIT 1").fetchone() == (12, "substring_search")
        else:
            if recovery_version is not None:
                expected = (recovery_version,)
            elif historical:
                expected = before.execute("PRAGMA user_version").fetchone()
            else:
                expected = (5,)
            actual = after.execute("PRAGMA user_version").fetchone()
            assert actual == expected, f"{upgraded.name}: recovery user_version {actual} expected {expected}"
        for db in (before, after):
            assert db.execute("PRAGMA integrity_check").fetchall() == [("ok",)]
            assert db.execute("PRAGMA foreign_key_check").fetchall() == []
        return len(tables)


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    if not __debug__:
        raise RuntimeError("Run without -O: assertions enforce the fixture checks")
    scratch = ROOT / "target"
    scratch.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="core12-history-", dir=scratch) as temporary:
        work = Path(temporary)
        cargo = ("cargo", "run", "--locked", "--offline")
        seed = (ROOT / "tests/fixtures/core12_seed.rs").read_text()
        for revision, todo, recovery_version in HISTORY:
            checkout, original, upgraded = (work / f"{revision[:7]}-{name}" for name in ("src", "old", "new"))
            checkout.mkdir()
            original.mkdir(mode=0o700)
            archive = work / "source.tar"
            command("git", "archive", "--output", archive, revision, "Cargo.lock", "Cargo.toml",
                    "crates", "src-tauri", "config", ".cargo", "rust-toolchain.toml")
            with tarfile.open(archive) as source:
                source.extractall(checkout, filter="data")
            example = checkout / "crates/graph-core/examples/core12_seed.rs"
            example.parent.mkdir(exist_ok=True)
            example.write_text(seed.replace("/* TODO_INTENT */", "true," if todo else ""))
            command(*cargo, "--manifest-path", checkout / "Cargo.toml", "-p", "graph-core", "--example",
                    "core12_seed", "--", original,
                    # The revisions have the same Cargo package name/version.
                    # Do not let them share compiled artifacts or fingerprints.
                    env={**os.environ, "CARGO_TARGET_DIR": str(scratch / "schema12-history-build" / revision[:7])})
            with sql(original / GRAPH) as db:
                graph_id, = db.execute("SELECT id FROM graph_identity").fetchone()
                for table, count in {"pages": 5, "blocks": 7, "journals": 2, "inline_references": 3,
                                     "time_activities": 1, "time_intervals": 2, "time_requests": 3,
                                     "habits": 1, "habit_events": 1}.items():
                    assert db.execute(f"SELECT count(*) FROM {quote(table)}").fetchone() == (count,), table
            stores = (Path(GRAPH), Path("recovery") / f"{graph_id}.sqlite3")
            with sql(original / stores[1]) as db:
                assert db.execute("PRAGMA user_version").fetchone() == (recovery_version,)
            assert not any(original.rglob("*-wal"))
            assert not any(original.rglob("*-journal"))
            original_hashes = [digest(original / store) for store in stores]
            shutil.copytree(original, upgraded)
            probe = (*cargo, "-p", "graph-ffi", "--example", "core12_upgrade", "--")
            tail = (upgraded, graph_id, str(todo).lower())
            for attempt in ("upgrade", "reopen"):
                command(*probe, "inspect", *tail)
                graph_tables, recovery_tables = (
                    compare(original / store, upgraded / store, i == 0) for i, store in enumerate(stores)
                )
                print(f"{revision[:7]} {attempt}: {graph_tables} graph and {recovery_tables} recovery tables match; integrity/FKs OK", flush=True)
            command(*probe, "exercise", *tail)
            assert [digest(original / store) for store in stores] == original_hashes
            print(f"{revision[:7]}: recovered both drafts, reapplied first-note request without duplication, maintained search index, originals unchanged", flush=True)


if __name__ == "__main__":
    main()
