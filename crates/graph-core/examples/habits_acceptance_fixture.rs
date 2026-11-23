//! Developer-only, synthetic Habits acceptance graphs. See docs/habits-acceptance.md.
use graph_core::{habits::*, Graph};
use rusqlite::{Connection, OpenFlags};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::{collections::BTreeSet, error::Error, fs, io::Write, path::{Component, Path, PathBuf}, process::Command, time::{SystemTime, UNIX_EPOCH}};
use uuid::Uuid;

type Result<T> = std::result::Result<T, Box<dyn Error>>;
const DAY: i64 = 86400;
const FILES: [&str; 3] = ["dense.sqlite3", "sparse.sqlite3", "mixed.sqlite3"];
const CHECKLIST: &str = "# Desktop acceptance (synthetic graphs only)\n\n\
Use a fresh isolated profile. Read manifest.json's time window before testing.\n\
Filter names below are semantic; use their localized equivalents.\n\n\
1. Open dense.sqlite3. All active and Due/negative: Continue to 95 unique D001-D095; pages 30,30,30,5. Archived: empty.\n\
2. Open sparse.sqlite3. Due/negative: two empty scans must offer Continue; then 30 and 5 results, S181-S215 exactly once. All active: 215; Archived: empty. Continue until explicit exhaustion, not until an empty page.\n\
3. Open mixed.sqlite3. All active: P1,P2,F1,F2,F3,N1,N2 (7). Due/negative: P1,P2,N1,N2 (4). Archived: A1,A2,A3 (3).\n\
4. In Mixed, complete P1: Due/negative becomes 3. Void that completion: 4. Restore: 3. Void again: 4. Archive P1: All 6, Due 3, Archived 4. Unarchive: 7,4,3.\n\
5. Switch Dense -> Sparse -> Mixed -> Dense. Filters and mutations must not leak across graphs; Dense still has 95 untouched habits. Close/reopen Mixed; changes persist.\n\
6. Close the app before verification or copying. --verify is only for untouched baselines. After edits use --verify-modified (structural checks, NOT baseline acceptance). Record native OS/app revision and pass/fail separately.\n";

#[derive(Clone, Serialize, Deserialize)]
struct Scenario {
    file: String,
    description: String,
    graph_id: Uuid,
    sha256: String,
    habits: Vec<HabitCreate>,
    // Golden answers are constructed from scenario indices, never query results.
    expected: [Vec<Uuid>; 3], // All, Due, Archived
    expected_page_lengths: [Vec<usize>; 3],
}

#[derive(Serialize, Deserialize)]
struct Manifest {
    format: u32,
    state: String,
    reference_utc_seconds: i64,
    reference_utc: String,
    manual_valid_from: i64,
    manual_valid_until_exclusive: i64,
    time_assumptions: String,
    source_revision: String,
    source_dirty: bool,
    result_limit: usize,
    scan_budget: usize,
    scenarios: Vec<Scenario>,
}

fn ensure(ok: bool, message: impl Into<String>) -> Result<()> {
    if ok { Ok(()) } else { Err(message.into().into()) }
}

fn now() -> Result<i64> { Ok(SystemTime::now().duration_since(UNIX_EPOCH)?.as_secs().try_into()?) }

fn scenario(index: usize, at: i64) -> Scenario {
    let count = [95, 215, 10][index];
    let mut habits = vec![];
    let mut expected: [Vec<Uuid>; 3] = Default::default();
    for n in 1..=count {
        let (name, negative, future, archived) = match index {
            0 => (format!("D{n:03}"), true, false, false),
            1 => (format!("S{n:03}"), n >= 206, n <= 180, false),
            _ => match n {
                1..=2 => (format!("P{n}"), false, false, false),
                3..=5 => (format!("F{}", n - 2), false, true, false),
                6..=7 => (format!("N{}", n - 5), true, false, false),
                _ => (format!("A{}", n - 7), true, false, true),
            },
        };
        // Fixed-width UUID text sorts exactly as the scenario indices in SQLite.
        let id = Uuid::from_u128(((index as u128 + 1) << 96) + n as u128);
        if archived { expected[2].push(id); } else {
            expected[0].push(id);
            if negative || !future { expected[1].push(id); }
        }
        habits.push(HabitCreate { id, definition: HabitDefinition {
            name, kind: if negative { HabitKind::Negative } else { HabitKind::Positive }, archived, native_notifications: false,
            due_clock: None, negative_timezone: None,
            schedule: (!negative).then(|| Schedule {
                anchor: at + if future { 30 * DAY } else { -30 * DAY },
                every: 8760, unit: IntervalUnit::Hours, mode: RecurrenceMode::Fixed,
                timezone: Some("Etc/UTC".into()),
            }),
        }});
    }
    Scenario {
        file: FILES[index].into(),
        description: ["Dense: 95 active negatives, no events", "Sparse: 180 future positives, 25 due positives, 10 negatives", "Mixed: 2 due, 3 future, 2 negative, 3 archived"][index].into(),
        graph_id: Uuid::nil(), sha256: String::new(), habits, expected,
        expected_page_lengths: match index {
            0 => [vec![30,30,30,5], vec![30,30,30,5], vec![0,0]],
            1 => [vec![30,30,30,30,30,30,30,5], vec![0,0,30,5], vec![0,0,0]],
            _ => [vec![7], vec![4], vec![3]],
        },
    }
}

// No arbitrary supplied graph paths: all operations are contained in the ignored
// repository test-artifacts directory. Reject symlinks at every existing component.
fn safe_existing(path: &Path) -> Result<()> {
    ensure(path.is_absolute(), "absolute path required")?;
    let mut part = PathBuf::new();
    for c in path.components() {
        ensure(matches!(c, Component::RootDir | Component::Normal(_)), "unsafe path component")?;
        part.push(c);
        ensure(!fs::symlink_metadata(&part)?.file_type().is_symlink(), "symlink target refused")?;
    }
    Ok(())
}

fn root(create: bool) -> Result<PathBuf> {
    let repository = Path::new(env!("CARGO_MANIFEST_DIR")).join("../..").canonicalize()?;
    let root = repository.join("test-artifacts");
    safe_existing(&repository)?;
    if create { match fs::create_dir(&root) {
        Ok(()) => (),
        Err(e) if e.kind() == std::io::ErrorKind::AlreadyExists => (),
        Err(e) => return Err(e.into()),
    } }
    safe_existing(&root)?;
    ensure(root.is_dir(), "artifact root is not a directory")?;
    Ok(root)
}

fn run_path(root: &Path, name: &str) -> Result<PathBuf> {
    ensure(name.starts_with("habits-acceptance-") && name.len() <= 120
        && name.bytes().all(|c| c.is_ascii_alphanumeric() || c == b'-'), "unsafe run name")?;
    let path = root.join(name);
    ensure(path.parent() == Some(root), "containment failure")?;
    Ok(path)
}

fn reserve(path: &Path) -> Result<()> {
    use std::os::unix::fs::DirBuilderExt;
    fs::DirBuilder::new().mode(0o700).create(path)?;
    safe_existing(path)
}

fn write_new(path: &Path, value: &impl Serialize) -> Result<()> {
    let mut file = fs::OpenOptions::new().write(true).create_new(true).open(path)?;
    serde_json::to_writer_pretty(&mut file, value)?;
    file.write_all(b"\n")?;
    file.sync_all()?;
    Ok(())
}

fn command(program: &str, args: &[&str]) -> Result<String> {
    let output = Command::new(program).args(args).output()?;
    ensure(output.status.success(), format!("{program} failed"))?;
    Ok(String::from_utf8(output.stdout)?.trim().to_owned())
}

fn checksum(path: &Path) -> Result<String> {
    let hash = command("sha256sum", &["--", path.to_str().ok_or("non-UTF8 path")?])?;
    let hash = hash.split_whitespace().next().ok_or("missing checksum")?;
    ensure(hash.len() == 64 && hash.bytes().all(|b| b.is_ascii_hexdigit()), "invalid checksum")?;
    Ok(hash.into())
}

fn closed(path: &Path) -> Result<()> {
    safe_existing(path)?;
    ensure(fs::metadata(path)?.is_file(), "not a regular graph file")?;
    for suffix in ["-wal", "-shm", "-journal"] {
        ensure(fs::symlink_metadata(format!("{}{suffix}", path.display())).is_err_and(|e| e.kind() == std::io::ErrorKind::NotFound),
            "close the app: SQLite sidecar present or inaccessible")?;
    }
    Ok(())
}

fn immutable_connection(path: &Path) -> Result<Connection> {
    use std::os::unix::ffi::OsStrExt;
    // Immutable is appropriate only for the explicitly closed fixture inputs.
    // Ordinary SQLite read-only opens can still create WAL/SHM sidecars.
    let encoded: String = path.as_os_str().as_bytes().iter().map(|b| format!("%{b:02X}")).collect();
    Ok(Connection::open_with_flags(format!("file:{encoded}?immutable=1"),
        OpenFlags::SQLITE_OPEN_READ_ONLY | OpenFlags::SQLITE_OPEN_URI)?)
}

fn query(g: &Graph, s: &Scenario, at: i64, baseline: bool, log: &mut dyn Write) -> Result<Vec<Value>> {
    let mut traces = vec![];
    for (f, filter) in [HabitFilter::All, HabitFilter::Due, HabitFilter::Archived].into_iter().enumerate() {
        let mut after = None;
        let mut found = vec![];
        let mut lengths = vec![];
        let mut terminal = false;
        for batch in 0..=s.habits.len() + 1 {
            let page = g.habit_query(filter, after, 30, at)?;
            let ids: Vec<_> = page.habits.iter().map(|h| h.id).collect();
            let trace = json!({"graph": s.file, "filter": filter, "batch": batch, "before": after,
                "after": page.after, "examined": page.examined, "exhausted": page.exhausted, "ids": ids});
            writeln!(log, "{trace}")?; log.flush()?;
            traces.push(trace);
            ensure(page.examined <= 90 && ids.len() <= 30 && ids.len() <= page.examined, "query bound violation")?;
            ensure(page.statuses.len() == ids.len(), "status count mismatch")?;
            ensure(ids.windows(2).all(|w| w[0] < w[1]) && ids.iter().all(|id| Some(*id) > after && Some(*id) <= page.after), "unordered IDs / invalid cursor range")?;
            for (h, status) in page.habits.iter().zip(&page.statuses) {
                ensure(status.habit_id == h.id, "status identity mismatch")?;
                if h.definition.kind == HabitKind::Positive && !h.definition.archived {
                    ensure(status.positive == g.habit_status(h.id, at)?.positive, "status API disagreement")?;
                }
            }
            if page.examined > 0 || !page.exhausted {
                ensure(page.after > after, "repeated or regressing scan cursor")?;
            }
            if baseline {
                let start = s.habits.iter().position(|h| Some(h.id) > after).unwrap_or(s.habits.len());
                ensure(start + page.examined <= s.habits.len(), "examined beyond raw candidates")?;
                if page.examined > 0 {
                    ensure(page.after == Some(s.habits[start + page.examined - 1].id), "scanned cursor does not match examined count")?;
                }
                ensure(!page.exhausted || start + page.examined == s.habits.len(), "premature raw exhaustion")?;
            }
            found.extend(ids);
            lengths.push(page.habits.len());
            after = page.after;
            if page.exhausted {
                // A terminal page must remain terminal; count is not exhaustion.
                let tail = g.habit_query(filter, after, 30, at)?;
                ensure(tail.exhausted && tail.habits.is_empty(), "false terminal exhaustion")?;
                terminal = true;
                break;
            }
        }
        ensure(terminal, "query did not terminate")?;
        ensure(found.iter().copied().collect::<BTreeSet<_>>().len() == found.len(), "duplicate result")?;
        if baseline {
            ensure(found == s.expected[f], format!("{} {filter:?}: skipped/unexpected IDs", s.file))?;
            // Permit an additional empty terminal/lookahead call, but not skipped batches.
            if lengths.last() == Some(&0) && lengths.len() == s.expected_page_lengths[f].len() + 1 { lengths.pop(); }
            ensure(lengths == s.expected_page_lengths[f], format!("{} {filter:?}: unexpected page lengths {lengths:?}", s.file))?;
        }
    }
    Ok(traces)
}

fn verify_graph(directory: &Path, s: &Scenario, at: i64, baseline: bool, log: &mut dyn Write) -> Result<Value> {
    let path = directory.join(&s.file);
    closed(&path)?;
    let before = checksum(&path)?;
    let conn = immutable_connection(&path)?;
    let identity: String = conn.query_row("SELECT id FROM graph_identity WHERE singleton=1", [], |r| r.get(0))?;
    let identity = Uuid::parse_str(&identity)?;
    ensure(identity == s.graph_id, "graph identity mismatch")?;
    if baseline { ensure(before == s.sha256, "baseline checksum changed: use --verify-modified for manual edits")?; }
    let integrity: String = conn.query_row("PRAGMA integrity_check", [], |r| r.get(0))?;
    ensure(integrity == "ok" && !conn.prepare("PRAGMA foreign_key_check")?.exists([])?, "SQLite integrity failure")?;
    let count: i64 = conn.query_row("SELECT count(*) FROM habits", [], |r| r.get(0))?;
    let events: i64 = conn.query_row("SELECT count(*) FROM habit_events", [], |r| r.get(0))?;
    let enabled: bool = conn.query_row("SELECT enabled FROM extensions WHERE graph_id=?1 AND extension_id='graphdesk.habits'", [identity.to_string()], |r| r.get(0))?;
    ensure(enabled, "Habits not enabled")?;
    if baseline {
        let versions: i64 = conn.query_row("SELECT count(*) FROM habit_versions", [], |r| r.get(0))?;
        ensure(count == s.habits.len() as i64 && events == 0 && versions == count, "baseline counts changed")?;
    }
    drop(conn);
    // There is no public read-only Graph constructor. Exercise real-core queries
    // on a private byte copy AFTER exact current-schema inspection. Never open
    // supplied input via Graph::open (which configures WAL and runs migrations).
    let scratch = tempfile::tempdir()?;
    let copy = scratch.path().join("query.sqlite3");
    let mut destination = fs::OpenOptions::new().write(true).create_new(true).open(&copy)?;
    std::io::copy(&mut fs::File::open(&path)?, &mut destination)?;
    destination.sync_all()?; drop(destination);
    // Exact supported history is checked before any writable core open. This
    // inspection may create sidecars, so it too runs only on the private copy.
    ensure(Graph::inspect_identity(&copy, true)? == identity, "copy identity mismatch")?;
    let g = Graph::open_expected(&copy, identity, true)?;
    if baseline {
        for input in &s.habits {
            let actual = g.habit_get(input.id)?;
            ensure(actual.revision == 0 && actual.definition == input.definition, "baseline definition changed")?;
            ensure(g.habit_events(input.id, None, 100)?.is_empty(), "baseline events present")?;
        }
    }
    let traces = query(&g, s, at, baseline, log)?;
    drop(g); drop(scratch);
    closed(&path)?;
    ensure(checksum(&path)? == before, "source changed during verification")?;
    Ok(json!({"file": s.file, "graph_id": identity, "habits": count, "events": events,
        "sha256": before, "integrity": "ok", "foreign_keys": "ok", "query_batches": traces.len()}))
}

fn verify(directory: &Path, baseline: bool, log: &mut dyn Write) -> Result<Value> {
    safe_existing(directory)?;
    let manifest_path = directory.join("manifest.json");
    safe_existing(&manifest_path)?;
    let m: Manifest = serde_json::from_reader(fs::File::open(manifest_path)?)?;
    ensure(m.format == 1 && m.state == "initial-baseline" && m.result_limit == 30 && m.scan_budget == 90, "unsupported manifest")?;
    ensure(m.scenarios.len() == 3, "expected exactly three graphs")?;
    let mut identities = BTreeSet::new();
    let mut results = vec![];
    for (i, s) in m.scenarios.iter().enumerate() {
        let golden = scenario(i, m.reference_utc_seconds);
        ensure(s.file == FILES[i] && s.habits == golden.habits && s.expected == golden.expected
            && s.expected_page_lengths == golden.expected_page_lengths, "manifest golden data mismatch")?;
        ensure(!s.graph_id.is_nil() && identities.insert(s.graph_id), "graphs not independent")?;
        results.push(verify_graph(directory, s, m.reference_utc_seconds, baseline, log)?);
    }
    let wall = now()?;
    let valid = wall >= m.manual_valid_from && wall < m.manual_valid_until_exclusive;
    Ok(json!({"status": "PASS", "mode": if baseline { "initial-baseline" } else { "modified-structural-only-NOT-baseline" },
        "evaluation_utc_seconds": m.reference_utc_seconds, "manual_time_assumptions_current": valid,
        "warning": if !baseline { "historical structural checks only; manual edits may change all original time/membership assumptions" }
            else if valid { "manual window valid; queries evaluated at recorded instant" }
            else { "manual window EXPIRED/not started: historical query verification only; regenerate before desktop acceptance" },
        "graphs": results}))
}

fn generate(directory: &Path) -> Result<()> {
    reserve(directory)?;
    write_new(&directory.join("INCOMPLETE.json"), &json!({"status":"INCOMPLETE", "instruction":"Retain partial output; do not open as accepted fixtures."}))?;
    let outcome = (|| -> Result<()> {
        let at = now()?;
        let mut m = Manifest {
            format: 1, state: "initial-baseline".into(), reference_utc_seconds: at,
            reference_utc: chrono::DateTime::from_timestamp(at, 0).ok_or("invalid reference time")?.to_rfc3339(),
            manual_valid_from: at - DAY, manual_valid_until_exclusive: at + 14 * DAY,
            time_assumptions: "Etc/UTC; due anchors reference-30 days; future anchors reference+30 days; fixed 8760 elapsed hours. Manual trial within reference-1 day..reference+14 days preserves baseline membership and completion window. No machine clock changes.".into(),
            source_revision: command("git", &["rev-parse", "HEAD"])?,
            source_dirty: !command("git", &["status", "--porcelain", "--untracked-files=normal"])?.is_empty(),
            result_limit: 30, scan_budget: 90, scenarios: vec![],
        };
        for i in 0..3 {
            let mut s = scenario(i, at);
            let path = directory.join(&s.file);
            let mut g = Graph::create(&path)?;
            g.extension_configure("graphdesk.habits", true)?;
            s.graph_id = g.id()?;
            for habit in &s.habits { g.habit_create(habit.clone())?; }
            drop(g); // All writers closed before checksumming, reopening, or announcing ready.
            closed(&path)?;
            s.sha256 = checksum(&path)?;
            m.scenarios.push(s);
        }
        write_new(&directory.join("manifest.json"), &m)?;
        let mut checklist = fs::OpenOptions::new().write(true).create_new(true).open(directory.join("MANUAL.md"))?;
        checklist.write_all(CHECKLIST.as_bytes())?; checklist.sync_all()?;
        let mut log = fs::OpenOptions::new().write(true).create_new(true).open(directory.join("query-trace.jsonl"))?;
        let summary = verify(directory, true, &mut log)?;
        write_new(&directory.join("verification.json"), &summary)?;
        log.sync_all()?;
        fs::remove_file(directory.join("INCOMPLETE.json"))?;
        println!("PASS: closed baseline graphs ready in {}", directory.display());
        for name in FILES { println!("{}", directory.join(name).display()); }
        Ok(())
    })();
    if let Err(error) = &outcome {
        eprintln!("INCOMPLETE: retained {}: {error}", directory.display());
    }
    outcome
}

fn main() -> Result<()> {
    let args: Vec<_> = std::env::args().skip(1).collect();
    // Run from the repository root: source revision must describe this checkout.
    std::env::set_current_dir(Path::new(env!("CARGO_MANIFEST_DIR")).join("../.."))?;
    let root = root(!args.first().is_some_and(|a| a.starts_with("--verify")))?;
    match args.as_slice() {
        [] => generate(&run_path(&root, &format!("habits-acceptance-{}", Uuid::new_v4()))?),
        [mode, name] if mode == "--generate" => generate(&run_path(&root, name)?),
        [mode, name] if mode == "--verify" || mode == "--verify-modified" => {
            let directory = run_path(&root, name)?;
            safe_existing(&directory)?;
            ensure(fs::symlink_metadata(directory.join("INCOMPLETE.json")).is_err_and(|e| e.kind() == std::io::ErrorKind::NotFound),
                "INCOMPLETE generation: retain output for diagnosis; generate a new run")?;
            let summary = verify(&directory, mode == "--verify", &mut std::io::stderr())?;
            println!("{}", serde_json::to_string(&summary)?);
            Ok(())
        },
        _ => Err("usage: habits_acceptance_fixture [--generate|--verify|--verify-modified habits-acceptance-NAME]".into()),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn real_core_baselines_ordering_and_no_overwrite() -> Result<()> {
        let temp = tempfile::tempdir()?;
        let directory = temp.path().join("habits-acceptance-test");
        generate(&directory)?;
        let original = fs::read(directory.join("manifest.json"))?;
        assert!(generate(&directory).is_err());
        assert_eq!(fs::read(directory.join("manifest.json"))?, original);
        let before: Vec<_> = FILES.iter().map(|f| checksum(&directory.join(f)).unwrap()).collect();
        verify(&directory, true, &mut std::io::sink())?;
        for (f, hash) in FILES.iter().zip(before) { assert_eq!(checksum(&directory.join(f))?, hash); }
        // Deliberate manual modification is never reported as baseline success.
        let mut g = Graph::open(directory.join(FILES[2]))?;
        let m: Manifest = serde_json::from_slice(&original)?;
        let mut h = g.habit_get(m.scenarios[2].habits[0].id)?;
        h.definition.archived = true;
        g.habit_update(h.id, h.revision, h.definition)?;
        drop(g);
        assert!(verify(&directory, true, &mut std::io::sink()).is_err());
        let modified = verify(&directory, false, &mut std::io::sink())?;
        assert_eq!(modified["mode"], "modified-structural-only-NOT-baseline");
        // A supplied symlink is rejected without following it.
        fs::rename(directory.join("manifest.json"), directory.join("original.json"))?;
        std::os::unix::fs::symlink(directory.join("original.json"), directory.join("manifest.json"))?;
        assert!(verify(&directory, false, &mut std::io::sink()).is_err());
        Ok(())
    }

    #[test]
    fn unsafe_paths_and_symlinks_are_rejected() -> Result<()> {
        use std::os::unix::fs::symlink;
        let temp = tempfile::tempdir()?;
        for name in ["../escape", "habits-acceptance-../escape", "/tmp/escape", "habits-acceptance-x/y", "normal-profile"] {
            assert!(run_path(temp.path(), name).is_err());
        }
        let target = temp.path().join("habits-acceptance-link");
        symlink(temp.path(), &target)?;
        assert!(safe_existing(&target).is_err());
        assert!(reserve(&target).is_err());
        assert!(write_new(&target, &json!({})).is_err());
        assert!(safe_existing(&target.join("child")).is_err());
        Ok(())
    }

    #[test]
    fn completion_void_restore_archive_unarchive_on_disposable_sqlite() -> Result<()> {
        let temp = tempfile::tempdir()?;
        let s = scenario(2, 1_800_000_000);
        let mut g = Graph::create(temp.path().join("mutations.sqlite3"))?;
        g.extension_configure("graphdesk.habits", true)?;
        for h in &s.habits { g.habit_create(h.clone())?; }
        let at = 1_800_000_000;
        let id = s.habits[0].id;
        let check = |g: &Graph, due: Vec<Uuid>, all: Vec<Uuid>, archived: Vec<Uuid>| -> Result<()> {
            let mut expected = s.clone(); expected.expected = [all, due, archived];
            for f in 0..3 { expected.expected_page_lengths[f] = vec![expected.expected[f].len()]; }
            query(g, &expected, at, true, &mut std::io::sink())?; Ok(())
        };
        check(&g, s.expected[1].clone(), s.expected[0].clone(), s.expected[2].clone())?;
        let without = |v: &[Uuid]| v.iter().copied().filter(|x| *x != id).collect::<Vec<_>>();
        let e = g.habit_record(EventInput { id: Uuid::new_v4(), habit_id: id, kind: EventKind::Completion,
            occurred_at: at, period_start: None, period_end: None }, at)?;
        check(&g, without(&s.expected[1]), s.expected[0].clone(), s.expected[2].clone())?;
        let e = g.habit_correct(e.id, e.revision, true)?;
        check(&g, s.expected[1].clone(), s.expected[0].clone(), s.expected[2].clone())?;
        let e = g.habit_correct(e.id, e.revision, false)?;
        check(&g, without(&s.expected[1]), s.expected[0].clone(), s.expected[2].clone())?;
        // Void again so archive/unarchive proves due membership also returns.
        g.habit_correct(e.id, e.revision, true)?;
        let mut h = g.habit_get(id)?; h.definition.archived = true;
        let h = g.habit_update(id, h.revision, h.definition)?;
        let mut archived = s.expected[2].clone(); archived.push(id); archived.sort();
        check(&g, without(&s.expected[1]), without(&s.expected[0]), archived)?;
        let mut definition = h.definition; definition.archived = false;
        g.habit_update(id, h.revision, definition)?;
        drop(g);
        let g = Graph::open(temp.path().join("mutations.sqlite3"))?;
        check(&g, s.expected[1].clone(), s.expected[0].clone(), s.expected[2].clone())?;
        Ok(())
    }
}
