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
import traceback
from zipfile import ZipFile
from xml.etree import ElementTree

from core12_history import GRAPH, HISTORY, ROOT, compare, sql

PACKAGE = "org.graphdesk.android"
B6_SHA = "b6de9c8d072821cfd12c56bc9cce4633ea19d981"
V25_SHA = "12d5a9931cbda094ee23014cee2f7fd70b58731b"
GRAPH_TABLES = 42
RECOVERY_TABLES = 3
OPEN_FAILED = "Could not open the local graph library."
OPEN_CONFLICT = "The saved note changed. Reload it before saving again."
REQUIRED = {
    "suite": {
        "AndroidGraphTest#journalFeedReadsExistingDaysAndKeepsGraphAndBlockIdentity",
        "AndroidGraphTest#todoJournalBlockIsAppendedOnceWithTaskStatusAndRetriesIdempotently",
        "AndroidGraphTest#deferredFirstJournalBlockCreatesTheDayOnlyForNonblankContentAndReplays",
        "AndroidGraphTest#journalSplitUsesUtf16OffsetsAndInsertBeforePreservesOriginalBlock",
        "AndroidGraphTest#journalTodoRecoveryPersistsIntentAndResumesEachInterruptedWindowExactlyOnce",
        "AndroidGraphTest#workspaceOpensTrackingAndGuardsNavigationWhileEditing",
        "AndroidGraphTest#timeTrackingReplaysLostAcknowledgementAndReopensOnlyInItsGraph",
        "AndroidGraphTest#draftCaptureSurvivesReopenWithoutChangingTheSavedNote",
        "AndroidGraphTest#switchesABAPreservesIdentitiesAndReopensTheLastGraph",
        "AndroidGraphTest#adoptsTheVerifiedN1NoteWithoutChangingIdentityOrText",
        "AndroidGraphTest#reconcilesCommittedActivationAndSaveAfterLostAcknowledgements",
        "JournalDayBoundaryTest#rtlKeyboardReorderRevealsTheSameFocusedBlockAtBothEndsOfATallDay",
        "JournalDayBoundaryTest#enterNearTheBottomOfATallDayRevealsTheNestedSplitWithoutTopAligningIt",
        "JournalDayBoundaryTest#scrollModeSwitchesLiveInBothDirectionsAndPreservesPosition",
        "JournalDayBoundaryTest#bodyHoldSelectsAndGroupMoveKeepsOrderWithoutOpeningDotMenu",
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


def _escape_command(value):
    return value.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


def workflow(level, title, message):
    if level not in {"notice", "error"}:
        raise ValueError(f"unsupported workflow command level: {level}")
    safe_title = title.replace("%", "").replace("\r", " ").replace("\n", " ").strip()
    raw = message if message is not None else ""
    chunks = []
    remaining = raw
    # GitHub caps annotations per step; keep each chunk well under the 4096
    # character annotation limit so one diagnostics message uses few chunks.
    limit = 3500
    while remaining:
        size = min(len(remaining), limit)
        while size > 0 and len(_escape_command(remaining[:size])) > limit:
            size -= 1
        if size == 0:
            size = 1
        newline = remaining.rfind("\n", 0, size + 1)
        if newline >= 0 and newline + 1 >= max(1, size // 2):
            size = newline + 1
        chunks.append(remaining[:size])
        remaining = remaining[size:]
    if not chunks:
        chunks = [""]
    total = len(chunks)
    for index, chunk in enumerate(chunks, 1):
        suffix = f" ({index}/{total})" if total > 1 else ""
        print(f"::{level} title={safe_title}{suffix}::{_escape_command(chunk)}", flush=True)


def notice(title, message):
    workflow("notice", title, message)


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


def seed_compatible(checkout, revision, original):
    assert revision == B6_SHA
    assert subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=checkout, text=True).strip() == revision
    source = (ROOT / "tests/fixtures/core12_b6de9c8_seed.rs").read_text()
    example = checkout / "crates/graph-core/examples/core12_b6de9c8_seed.rs"
    example.parent.mkdir(exist_ok=True)
    example.write_text(source)
    subprocess.run(["cargo", "run", "--locked", "--jobs", "1", "-p", "graph-core", "--example",
                    "core12_b6de9c8_seed", "--", original], check=True, cwd=checkout, stdout=sys.stderr,
                   env={**os.environ, "CARGO_TARGET_DIR": str(checkout / "target/core12-seed-host")})
    with sql(original / GRAPH) as db:
        graph_id, = db.execute("SELECT id FROM graph_identity").fetchone()
        assert db.execute("SELECT title FROM pages").fetchall() == [("Android Foundation",)]
        assert db.execute("SELECT content, parent_id FROM blocks").fetchall() == [("Foundation — untouched", None)]
        assert len(db.execute("SELECT name FROM sqlite_schema WHERE type='table'").fetchall()) == GRAPH_TABLES
    with sql(original / f"recovery/{graph_id}.sqlite3") as db:
        assert db.execute("PRAGMA user_version").fetchone() == (2,)
        assert db.execute("SELECT count(*) FROM recovery_drafts").fetchone() == (1,)
        assert db.execute("SELECT count(*) FROM pending_journal_notes").fetchone() == (1,)
        assert len(db.execute("SELECT name FROM sqlite_schema WHERE type='table'").fetchall()) == RECOVERY_TABLES
    assert not any(original.rglob("*-wal"))
    assert not any(original.rglob("*-journal"))
    print(graph_id)


def consistent_copy(pulled):
    consistent = pulled.with_suffix(".closed.sqlite3")
    # The app was stopped before the whole subtree was copied. Honor any WAL
    # frames in that disposable copy before comparing the logical contents.
    with closing(sqlite3.connect(pulled.as_uri() + "?mode=ro", uri=True)) as source:
        with closing(sqlite3.connect(consistent)) as destination:
            source.backup(destination)
            assert destination.execute("PRAGMA journal_mode=delete").fetchone() == ("delete",)
    return consistent


def compare_sandbox(phase, original, snapshot, graph_id):
    assert phase in {"baseline", "incompatible", "upgrade", "reopen", "post-recovery"}, phase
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

    for path, expected in ((Path(GRAPH), GRAPH_TABLES), (Path("recovery") / f"{graph_id}.sqlite3", RECOVERY_TABLES)):
        with sql(original / path) as db:
            assert len(db.execute("SELECT name FROM sqlite_schema WHERE type='table'").fetchall()) == expected, path.name
    counts = []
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
        consistent = consistent_copy(pulled)
        if path.name == GRAPH:
            historical = phase in {"baseline", "incompatible"}
            counts.append(compare(original / path, consistent, graph=True, historical=historical))
            if phase in {"upgrade", "reopen"}:
                with sql(consistent) as db:
                    trigrams(db, edited=False)
        elif phase == "baseline":
            counts.append(compare(original / path, consistent, graph=False, recovery_version=3))
            with sql(original / path) as before, sql(consistent) as after:
                assert after.execute("PRAGMA user_version").fetchone() == (3,)
                if before.execute("PRAGMA user_version").fetchone() == (2,):
                    note_count, = before.execute("SELECT count(*) FROM pending_journal_notes").fetchone()
                    assert after.execute("SELECT count(*) FROM pending_journal_notes").fetchone() == (note_count,)
                    assert after.execute("SELECT count(*) FROM pending_journal_notes WHERE todo=0").fetchone() == (note_count,)
        else:
            counts.append(compare(original / path, consistent, graph=False,
                                  historical=phase == "incompatible"))
            if phase in {"upgrade", "reopen"}:
                with sql(original / path) as before, sql(consistent) as after:
                    if before.execute("PRAGMA user_version").fetchone() == (2,):
                        note_count, = before.execute("SELECT count(*) FROM pending_journal_notes").fetchone()
                        assert after.execute("SELECT count(*) FROM pending_journal_notes").fetchone() == (note_count,)
                        assert after.execute("SELECT count(*) FROM pending_journal_notes WHERE todo=0").fetchone() == (note_count,)
    if phase == "post-recovery":
        message = "Post-recovery integrity and FK checks passed on both databases; old trigram hits removed and new hits found on the same block."
    elif phase == "baseline":
        with sql(original / f"recovery/{graph_id}.sqlite3") as db:
            original_version, = db.execute("PRAGMA user_version").fetchone()
        migrated = "v2 pending note migrated to todo=0" if original_version == 2 else "v3 pending TODO preserved"
        message = (f"{counts[0]} graph tables and {counts[1]} recovery tables match original rows; "
                   f"graph history remains v11; recovery user_version=3 ({migrated}); integrity/FK OK.")
    elif phase == "incompatible":
        message = (f"{counts[0]} graph tables and {counts[1]} recovery tables remain unchanged after the "
                   f"historical OpenFailed/Conflict activation; integrity/FK OK.")
    else:
        note = " v12 trigram backfill verified by original row IDs."
        message = f"{counts[0]} graph tables and {counts[1]} recovery tables match; integrity and FK checks passed.{note}"
    if phase != "post-recovery":
        assert counts == [GRAPH_TABLES, RECOVERY_TABLES], counts
    summary(f"- {phase}: {message}")
    notice(f"CORE-12 {phase} databases", message)


def compare_compatible(phase, original, snapshot, graph_id):
    assert phase == "historical-open", phase
    with sql(original / GRAPH) as db:
        assert db.execute("SELECT title FROM pages").fetchall() == [("Android Foundation",)]
        assert db.execute("SELECT content, parent_id FROM blocks").fetchall() == [("Foundation — untouched", None)]
    with sql(original / f"recovery/{graph_id}.sqlite3") as db:
        assert db.execute("PRAGMA user_version").fetchone() == (2,)
        assert db.execute("SELECT count(*) FROM recovery_drafts").fetchone() == (1,)
        assert db.execute("SELECT count(*) FROM pending_journal_notes").fetchone() == (1,)
    counts = []
    for path in (Path(GRAPH), Path("recovery") / f"{graph_id}.sqlite3"):
        pulled = snapshot / path
        assert pulled.is_file(), pulled.name
        consistent = consistent_copy(pulled)
        counts.append(compare(original / path, consistent, graph=path.name == GRAPH, historical=True))
        if path.name != GRAPH:
            with sql(consistent) as db:
                assert db.execute("PRAGMA user_version").fetchone() == (2,)
                assert db.execute("SELECT count(*) FROM recovery_drafts").fetchone() == (1,)
                assert db.execute("SELECT count(*) FROM pending_journal_notes").fetchone() == (1,)
    assert counts == [GRAPH_TABLES, RECOVERY_TABLES], counts
    message = (f"{counts[0]} graph tables and {counts[1]} recovery tables remain unchanged after the "
               f"b6de9c8-compatible single-page historical open; pending draft and pending note preserved; integrity/FK OK.")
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


def window(path, diagnose=False, failure=False):
    try:
        nodes = ElementTree.parse(path).iter("node")
        values = [node.get(field, "") for node in nodes if node.get("package") == PACKAGE
                  for field in ("text", "content-desc") if node.get(field)]
    except ElementTree.ParseError as error:
        if diagnose:
            notice("CORE-12 MainActivity window",
                   f"invalid window XML in {path.name} ({path.stat().st_size if path.exists() else 0} bytes): {error}")
        raise SystemExit(1)
    if failure:
        found = any(OPEN_FAILED in value for value in values) and any(OPEN_CONFLICT in value for value in values)
    else:
        # Compose actions may merge the title into contentDescription. For b6de9c8
        # the fixture's legacy note text is also direct evidence of a successful open.
        found = any("Android Foundation" in value or "Foundation — untouched" in value for value in values)
    if diagnose and not found:
        notice("CORE-12 MainActivity window", "; ".join(dict.fromkeys(values)) or "No GraphDesk accessibility text")
    if not found:
        if failure:
            raise SystemExit(
                f"b6de9c8 rich-fixture OpenFailed/Conflict labels were not observed; "
                f"window values: {'; '.join(dict.fromkeys(values)) or 'none'}"
            )
        raise SystemExit(
            f"historical graph title or note was not observed; "
            f"window values: {'; '.join(dict.fromkeys(values)) or 'none'}"
        )
    if failure:
        notice("CORE-12 b6de9c8 rich fixture", f"Observed exact OpenFailed/Conflict labels: {OPEN_FAILED} {OPEN_CONFLICT}")


def parse_log(lines):
    fields = {}
    outcomes = []
    final = []
    status = {0: "PASS", -1: "ERROR", -2: "FAIL", -3: "IGNORED", -4: "ASSUMPTION"}
    prefix = "INSTRUMENTATION_STATUS: "
    current = None
    for line in lines:
        if line.startswith(prefix):
            rest = line[len(prefix):]
            current = None
            if "=" in rest:
                name, value = rest.split("=", 1)
                fields[name] = value
                if name in {"stack", "stream"}:
                    current = name
        elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            code = int(line.rsplit(" ", 1)[1])
            if code != 1 and {"class", "test"} <= fields.keys():
                detail = (fields.get("stack") or fields.get("stream") or "").strip()
                outcomes.append((status.get(code, f"UNKNOWN({code})"),
                                 f"{fields['class']}#{fields['test']}", detail))
            fields = {}
            current = None
        elif line.startswith("INSTRUMENTATION_CODE: "):
            final.append(int(line.rsplit(" ", 1)[1]))
            current = None
        elif current is not None:
            fields[current] += "\n" + line
        else:
            current = None
    rollup = [int(match[1]) for line in lines if (match := re.fullmatch(r"OK \((\d+) tests?\)", line.strip()))]
    return outcomes, final, rollup


def logcat_excerpt(text):
    keys = ("FATAL EXCEPTION", "AndroidRuntime", "Caused by", "AssertionError", "ComposeTimeoutException",
            "TimeoutException", "Process: org.graphdesk", "ANR in", "am_instrument")
    lines = [line for line in text.splitlines() if any(key in line for key in keys)]
    if not lines:
        lines = text.splitlines()[-30:]
    return "\n".join(lines)[-4000:]


def failure_details_section(failures):
    if not failures:
        return ""
    blocks = []
    for name, detail in failures:
        body = detail.strip() or "(no stack or stream in instrumentation output)"
        blocks.append(f"`{name}`\n\n```\n{body[:6000]}\n```")
    return "\n\n#### Failure details\n\n" + "\n\n".join(blocks) + "\n"


def results(phase, path, exit_code, logcat=None):
    lines = path.read_text(errors="replace").splitlines()
    outcomes, final, rollup = parse_log(lines)
    summary(f"\n#### {phase} — class/method outcomes\n")
    for outcome, test, _ in outcomes:
        summary(f"- {outcome}: `{test}`")
    passed = sum(outcome == "PASS" for outcome, _, _ in outcomes)
    summary(f"\n{passed}/{len(outcomes)} passed; adb/timeout exit `{exit_code}`, instrumentation completion `{final}`.\n")
    failures = [(name, detail) for outcome, name, detail in outcomes if outcome != "PASS"]
    if exit_code != 0 and not failures:
        tail = "\n".join(lines[-40:])
        failures.append((phase, f"instrumentation exit {exit_code}\n{tail}"))
    logcat_text = logcat.read_text(errors="replace") if logcat and logcat.is_file() else ""
    if logcat_text.strip() and failures:
        logcat_info = logcat_excerpt(logcat_text)
        summary("\n#### Logcat excerpt\n\n```\n" + logcat_info + "\n```\n")
        failures = [(name, detail + "\nLogcat:\n" + logcat_info if logcat_info else detail)
                    for name, detail in failures]
    summary(failure_details_section(failures))
    notice(f"CORE-12 {phase} methods", "\n".join([
        f"{passed}/{len(outcomes)} passed; adb/timeout exit {exit_code}; instrumentation completion {final}.",
        *(f"{outcome}: {name}" for outcome, name, _ in outcomes),
        *([f"Failure details:"] + [f"{name}: {detail}" for name, detail in failures] if failures else []),
    ]))
    assert exit_code == 0 and final == [-1] and passed > 0 and passed == len(outcomes) and rollup == [passed], (
        "instrumentation did not report a complete passing run; see raw test log"
    )
    names = {name.removeprefix(PACKAGE + ".") for _, name, _ in outcomes}
    assert len(names) == passed, "duplicate class/method records"
    missing = REQUIRED[phase] - names - {name.split("#", 1)[0] for name in names}
    assert not missing, f"required methods or classes did not run: {sorted(missing)}"
    if phase != "suite":
        assert names == REQUIRED[phase], names


def suite_results(directory):
    manifest = directory / "manifest.tsv"
    assert manifest.is_file(), "suite manifest missing"
    rows = [line.split("\t") for line in manifest.read_text().splitlines() if line.strip()]
    assert rows, "suite manifest empty"
    assert len({row[0] for row in rows}) == len(rows), "duplicate suite invocations"
    expected_tests = set(REQUIRED["suite"])
    ran_tests = {row[0] for row in rows}
    outcomes = []
    failures = []
    complete = True
    for test, code_text, log_name, logcat_name in rows:
        code = int(code_text)
        lines = (directory / log_name).read_text(errors="replace").splitlines()
        parsed, final, rollup = parse_log(lines)
        logcat_path = directory / logcat_name
        logcat_text = logcat_path.read_text(errors="replace") if logcat_path.is_file() else ""
        if code == 124:
            complete = False
            tail = "\n".join(lines[-35:])
            detail = f"TIMEOUT after per-method budget (exit 124)\n{tail}"
            if logcat_text.strip():
                detail += "\nLogcat:\n" + logcat_excerpt(logcat_text)
            outcomes.append(("TIMEOUT", test, detail))
            failures.append((test, detail))
        elif parsed:
            for status, name, detail in parsed:
                short_name = name.removeprefix(PACKAGE + ".")
                extra = logcat_excerpt(logcat_text) if status != "PASS" and logcat_text.strip() else ""
                if extra:
                    detail = (detail + "\nLogcat:\n" + extra).strip()
                outcomes.append((status, short_name, detail))
                if status != "PASS":
                    failures.append((short_name, detail))
            if code != 0 or final != [-1] or rollup != [len(parsed)] or not all(
                    name == test for _, name, _ in [(s, n.removeprefix(PACKAGE + "."), d) for s, n, d in parsed]):
                complete = False
                detail = f"incomplete invocation: exit {code}; final {final}; rollup {rollup}"
                if logcat_text.strip():
                    detail += "\nLogcat:\n" + logcat_excerpt(logcat_text)
                failures.append((test, detail))
        else:
            complete = False
            tail = "\n".join(lines[-35:])
            detail = f"invocation exit {code}; no instrumentation outcome\n{tail}"
            if logcat_text.strip():
                detail += "\nLogcat:\n" + logcat_excerpt(logcat_text)
            outcomes.append(("ERROR", test, detail))
            failures.append((test, detail))
        if not any(name == test for _, name, _ in outcomes):
            outcomes.append(("INCOMPLETE", test, f"invocation exit {code}; final {final}; rollup {rollup}"))
            complete = False
    summary("\n#### suite — class/method outcomes\n")
    for outcome, name, _ in outcomes:
        summary(f"- {outcome}: `{name}`")
    passed = sum(outcome == "PASS" for outcome, _, _ in outcomes)
    summary(f"\n{passed}/{len(outcomes)} passed; {len(rows)} per-method invocations; complete={complete}.\n")
    summary(failure_details_section(failures))
    notice("CORE-12 suite methods", "\n".join([
        f"{passed}/{len(outcomes)} passed; {len(rows)} per-method invocations; complete={complete}.",
        *(f"{outcome}: {name}" for outcome, name, _ in outcomes),
        *([f"Failure details:"] + [f"{name}: {detail}" for name, detail in failures] if failures else []),
    ]))
    names = [name for _, name, _ in outcomes]
    assert len(names) == len(set(names)), "duplicate method outcomes"
    assert ran_tests == expected_tests, f"suite manifest mismatch: missing={sorted(expected_tests - ran_tests)} extra={sorted(ran_tests - expected_tests)}"
    assert names and set(names) == expected_tests, f"suite outcome mismatch: {sorted(set(names) ^ expected_tests)}"
    assert complete and passed == len(outcomes), "one or more focused suite methods failed or timed out"


def main(args):
    if not __debug__:
        raise RuntimeError("Run without -O: assertions enforce the gate")
    match args:
        case ["seed", checkout, revision, original]:
            seed(Path(checkout), revision, Path(original))
        case ["seed-compatible", checkout, revision, original]:
            seed_compatible(Path(checkout), revision, Path(original))
        case ["compare", phase, original, snapshot, graph_id]:
            if phase == "historical-open":
                compare_compatible(phase, Path(original), Path(snapshot), graph_id)
            else:
                compare_sandbox(phase, Path(original), Path(snapshot), graph_id)
        case ["native", apk]:
            native(Path(apk))
        case ["window", path, *flags]:
            window(Path(path), diagnose="--diagnose" in flags, failure="--failure" in flags)
        case ["results", phase, path, code] | ["results", phase, path, code, _]:
            logcat = Path(args[4]) if len(args) > 4 else None
            results(phase, Path(path), int(code), logcat)
        case ["suite-tests"]:
            for test in sorted(REQUIRED["suite"]):
                print(test)
        case ["suite-results", directory]:
            suite_results(Path(directory))
        case ["announce", level, title]:
            workflow(level, title, sys.stdin.read().rstrip("\n"))
        case _:
            raise SystemExit(
                "expected seed, seed-compatible, compare, native, window, results, suite-tests, "
                "suite-results or announce"
            )


if __name__ == "__main__":
    try:
        main(sys.argv[1:])
    except SystemExit as stopped:
        code = stopped.code
        command = sys.argv[1] if len(sys.argv) > 1 else "check"
        if code not in (0, None) and command != "window":
            reason = str(stopped) if not isinstance(code, int) else ""
            workflow("error", "CORE-12 check", f"{command}: exit {code}" + (f": {reason}" if reason else ""))
        raise
    except BaseException as error:
        workflow("error", "CORE-12 check", f"{type(error).__name__}: {error}\n{traceback.format_exc()}")
        raise
