#!/usr/bin/env python3
"""Helpers for the disposable hosted Android gate; never reads any live app data."""

from contextlib import closing
import os
from pathlib import Path
import re
import sqlite3
import struct
import subprocess
import sys
from zipfile import ZipFile
from xml.etree import ElementTree

from core12_history import GRAPH, HISTORY, ROOT, compare, sql

PACKAGE = "org.graphdesk.android"
REQUIRED = {
    "suite": {
        "AndroidGraphTest",
        "JournalDayBoundaryTest#rtlKeyboardReorderRevealsTheSameFocusedBlockAtBothEndsOfATallDay",
        "JournalDayBoundaryTest#enterNearTheBottomOfATallDayRevealsTheNestedSplitWithoutTopAligningIt",
        "JournalHistoryScrollTest#dayByDayInertiaStopsAtEachTallDayBoundaryAndAFreshGestureCanCrossIt",
        "JournalRemovalFocusTest#journalEnterSplitAndInsertBeforeKeepTheImeVisible",
        "JournalToolbarAndroidTest#customizationChangesHiddenOrderAndKeepsTheDraftFocusedInRtl",
    },
    "upgrade": {"Core12UpgradeTest#inspectHistoricalUpgrade"},
    "reopen": {"Core12UpgradeTest#inspectHistoricalUpgrade"},
    "recovery": {"Core12UpgradeTest#exerciseHistoricalUpgrade"},
}


def summary(message):
    print(message, flush=True)
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as output:
        print(message, file=output)


def notice(title, message):
    escaped = message.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
    print(f"::notice title={title}::{escaped}", flush=True)


def seed(checkout, revision, original):
    todo, version = next((todo, version) for sha, todo, version in HISTORY if revision == sha)
    assert subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=checkout, text=True).strip() == revision
    source = (ROOT / "tests/fixtures/core12_seed.rs").read_text()
    example = checkout / "crates/graph-core/examples/core12_seed.rs"
    example.parent.mkdir(exist_ok=True)
    example.write_text(source.replace("/* TODO_INTENT */", "true," if todo else ""))
    subprocess.run(["cargo", "run", "--locked", "--jobs", "1", "-p", "graph-core", "--example",
                    "core12_seed", "--", original], check=True, cwd=checkout, stdout=sys.stderr,
                   env={**os.environ, "CARGO_TARGET_DIR": str(checkout / "target/core12-seed-host")})
    with sql(original / GRAPH) as db:
        graph_id, = db.execute("SELECT id FROM graph_identity").fetchone()
        for table, count in {"pages": 5, "blocks": 7, "journals": 2, "inline_references": 3,
                             "time_activities": 1, "time_intervals": 2, "time_requests": 3}.items():
            assert db.execute(f"SELECT count(*) FROM {table}").fetchone() == (count,), table
    with sql(original / f"recovery/{graph_id}.sqlite3") as db:
        assert db.execute("PRAGMA user_version").fetchone() == (version,)
    print(graph_id)


def compare_sandbox(phase, original, snapshot, graph_id):
    counts = []
    with sql(original / GRAPH) as db:
        project_pages = set(db.execute("SELECT id FROM pages WHERE title IN ('Development', 'Development/Notes')"))
        assert len(project_pages) == 2
        trail, = db.execute("SELECT id FROM blocks WHERE content = 'Trail marker [[Development/Notes]]'").fetchone()
        parent, = db.execute("SELECT id FROM blocks WHERE content = '[[Development]] برنامه‌ريزي 😀'").fetchone()

    def trigrams(db, edited):
        def hits(table, phrase):
            return db.execute(f"SELECT t.id FROM {table}_trigram JOIN {table} t ON t.rowid={table}_trigram.rowid "
                              f"WHERE {table}_trigram MATCH ?", (f'"{phrase}"',)).fetchall()

        assert set(hits("pages", "velop")) == project_pages
        assert hits("blocks", "ریزی") == [(parent,)]
        assert hits("blocks", "ail mark") == ([] if edited else [(trail,)])
        assert hits("blocks", "covered ex") == ([(trail,)] if edited else [])

    for path in (Path(GRAPH), Path("recovery") / f"{graph_id}.sqlite3"):
        pulled = snapshot / path
        assert pulled.is_file(), pulled.name
        if phase == "post-recovery":
            with closing(sqlite3.connect(pulled.as_uri() + "?mode=ro", uri=True)) as db:
                assert db.execute("PRAGMA integrity_check").fetchall() == [("ok",)]
                assert db.execute("PRAGMA foreign_key_check").fetchall() == []
                if path.name == GRAPH:
                    trigrams(db, edited=True)
            continue
        consistent = pulled.with_suffix(".closed.sqlite3")
        # The app was stopped before the whole subtree was copied. Honor any WAL
        # frames in that disposable copy before comparing the logical contents.
        with closing(sqlite3.connect(pulled.as_uri() + "?mode=ro", uri=True)) as source:
            with closing(sqlite3.connect(consistent)) as destination:
                source.backup(destination)
                assert destination.execute("PRAGMA journal_mode=delete").fetchone() == ("delete",)
        counts.append(compare(original / path, consistent, graph=path.name == GRAPH,
                              historical=phase == "historical"))
        if path.name == GRAPH and phase != "historical":
            with sql(consistent) as db:
                trigrams(db, edited=False)
    if phase == "post-recovery":
        message = "Post-recovery integrity and FK checks passed on both databases; old trigram hits removed and new hits found on the same block."
    else:
        note = " v12 trigram backfill verified by original row IDs." if phase != "historical" else ""
        message = f"{counts[0]} graph tables and {counts[1]} recovery tables match; integrity and FK checks passed.{note}"
    summary(f"- {phase}: {message}")
    notice(f"CORE-12 {phase} databases", message)


def native(apk):
    with ZipFile(apk) as archive:
        libs = {name for name in archive.namelist() if name.startswith("lib/") and name.endswith(".so")}
        assert libs and all(name.startswith("lib/x86_64/") for name in libs), libs
        for library in ("libgraph_ffi.so", "libjnidispatch.so"):
            with archive.open(f"lib/x86_64/{library}") as file:
                header = file.read(20)
            assert header[:6] == b"\x7fELF\x02\x01" and struct.unpack_from("<H", header, 18) == (62,), library


def window(path, diagnose=False):
    nodes = ElementTree.parse(path).iter("node")
    values = [node.get(field, "") for node in nodes if node.get("package") == PACKAGE
              for field in ("text", "content-desc") if node.get(field)]
    # Compose actions may merge the title into contentDescription. For b6de9c8
    # the fixture's legacy note text is also direct evidence of a successful open.
    found = any("Android Foundation" in value or "Foundation — untouched" in value for value in values)
    if diagnose and not found:
        notice("CORE-12 MainActivity window", "; ".join(dict.fromkeys(values))[:600] or "No GraphDesk accessibility text")
    if not found:
        raise SystemExit(1)


def results(phase, path, exit_code):
    lines = path.read_text(errors="replace").splitlines()
    fields = {}
    outcomes = []
    final = []
    status = {0: "PASS", -1: "ERROR", -2: "FAIL", -3: "IGNORED", -4: "ASSUMPTION"}
    prefix = "INSTRUMENTATION_STATUS: "
    for line in lines:
        if line.startswith(prefix):
            name, _, value = line[len(prefix):].partition("=")
            if name in {"class", "test"}:
                fields[name] = value
        elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            code = int(line.rsplit(" ", 1)[1])
            if code != 1 and set(fields) == {"class", "test"}:
                outcomes.append((status.get(code, f"UNKNOWN({code})"), f"{fields['class']}#{fields['test']}"))
            fields.clear()
        elif line.startswith("INSTRUMENTATION_CODE: "):
            final.append(int(line.rsplit(" ", 1)[1]))
    summary(f"\n#### {phase} — class/method outcomes\n")
    for outcome, test in outcomes:
        summary(f"- {outcome}: `{test}`")
    passed = sum(outcome == "PASS" for outcome, _ in outcomes)
    summary(f"\n{passed}/{len(outcomes)} passed; adb/timeout exit `{exit_code}`, instrumentation completion `{final}`.\n")
    notice(f"CORE-12 {phase} methods", "\n".join([
        f"{passed}/{len(outcomes)} passed; adb/timeout exit {exit_code}; instrumentation completion {final}.",
        *(f"{outcome}: {name}" for outcome, name in outcomes),
    ]))
    rollup = [int(match[1]) for line in lines if (match := re.fullmatch(r"OK \((\d+) tests?\)", line.strip()))]
    assert exit_code == 0 and final == [-1] and passed > 0 and passed == len(outcomes) and rollup == [passed], (
        "instrumentation did not report a complete passing run; see raw test log"
    )
    names = {name.removeprefix(PACKAGE + ".") for _, name in outcomes}
    assert len(names) == passed, "duplicate class/method records"
    missing = REQUIRED[phase] - names - {name.split("#", 1)[0] for name in names}
    assert not missing, f"required methods or classes did not run: {sorted(missing)}"
    if phase != "suite":
        assert names == REQUIRED[phase], names


def main(args):
    if not __debug__:
        raise RuntimeError("Run without -O: assertions enforce the gate")
    match args:
        case ["seed", checkout, revision, original]:
            seed(Path(checkout), revision, Path(original))
        case ["compare", phase, original, snapshot, graph_id]:
            compare_sandbox(phase, Path(original), Path(snapshot), graph_id)
        case ["native", apk]:
            native(Path(apk))
        case ["window", path, *flags]:
            window(Path(path), diagnose="--diagnose" in flags)
        case ["results", phase, path, code]:
            results(phase, Path(path), int(code))
        case _:
            raise SystemExit("expected seed, compare, native or results")


if __name__ == "__main__":
    main(sys.argv[1:])
