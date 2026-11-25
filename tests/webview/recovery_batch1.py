"""Production WebKitGTK/IPC + SQLite on the smoke runner's isolated profile."""
import json
import sqlite3
import time
from uuid import uuid4

from smoke import persian_normalize


def run(work, start, close, click, paste, xdo, pump, shot, app):
    start()
    graph, = (work / 'data').rglob('GraphDesk Demo.sqlite3')

    def query(path, sql, args=()):
        with sqlite3.connect(path) as db:
            return db.execute(sql, args).fetchall()

    def until(test):
        deadline = time.monotonic() + 10
        while time.monotonic() < deadline:
            if test():
                return
            pump(.1)
        raise AssertionError('Recovery fixture state did not settle')

    def stop():
        # Startup and a just-acknowledged choice may still be finishing UI
        # work; the normal close guard intentionally rejects that first event.
        for _ in range(5):
            close(); pump(.6)
            if app().poll() is not None:
                assert app().returncode == 0
                return
        raise AssertionError('Disposable app did not close normally')

    journal_block = 'SELECT b.id,b.page_id FROM blocks b JOIN journals j ON j.page_id=b.page_id'
    until(lambda: len(query(graph, journal_block)) == 1)
    (block, page), = query(graph, journal_block)
    (graph_id,), = query(graph, 'SELECT id FROM graph_identity')
    store = graph.parent.parent / 'recovery' / (graph_id + '.sqlite3')
    current = 'this is test for recovery mode'
    shorter = 'this is'

    def text():
        return query(graph, 'SELECT content FROM blocks WHERE id=?', (block,))[0][0]

    def snapshots():
        return query(store, 'SELECT id,content FROM recovery_drafts ORDER BY updated_at,id')

    stop()
    with sqlite3.connect(graph) as db:
        db.create_function('persian_normalize', 1, persian_normalize, deterministic=True)
        db.execute('UPDATE blocks SET content=? WHERE id=?', (current, block))

    start(); shot('01-journal')
    # Lock only the disposable graph, so a shorter intentional edit is
    # captured in the independently durable store but cannot reach the graph.
    lock = sqlite3.connect(graph, isolation_level=None)
    lock.execute('BEGIN IMMEDIATE')
    try:
        click(600, 193); xdo('key', 'ctrl+a'); paste(shorter)
        until(lambda: store.exists() and [content for _, content in snapshots()] == [shorter])
        assert text() == current
        app().kill()
        assert app().wait(timeout=10) == -9
    finally:
        lock.execute('ROLLBACK'); lock.close()

    # No fixture writes to private SQLite while the app is running. Legacy
    # variants have no attributable lineage; include one identical copy.
    with sqlite3.connect(store) as db:
        for i, content in enumerate([current, 'this', 'this is test', 'this is test for recovery']):
            db.execute('INSERT INTO recovery_drafts(id,graph_id,page_id,block_id,base,revision,content,updated_at) VALUES(?,?,?,?,?,?,?,?)',
                       (str(uuid4()), graph_id, page, block, f'legacy base {i}', i, content, int(time.time()) - 20 + i))
    retained = snapshots()
    start(); shot('02-conflict-light')
    assert text() == current and snapshots() == retained
    xdo('key','Escape'); pump(); shot('03-later-retains')
    assert text() == current and snapshots() == retained
    stop()

    prefs = graph.parent.parent.parent.parent / 'config' / 'org.graphdesk.desktop' / 'preferences.json'
    prefs.write_text(json.dumps({'language':'fa','theme':'dark','calendar':'gregorian','search_mode':'original'}))
    prefs.chmod(0o600)
    window = start(); xdo('windowsize',window,420,840); pump(); shot('04-conflict-fa-dark')
    # From the focused heading: current, selected, earlier disclosure,
    # recovery details, Later, then Keep. Confirm via the second button.
    xdo('key','Tab','Tab','Tab','Tab','Tab','Tab','Return'); pump(); shot('05-keep-confirmation')
    xdo('key','Tab','Return')
    until(lambda: snapshots() == [])
    assert text() == current
    stop()

    start(); shot('06-restart-after-keep'); assert snapshots() == [] and text() == current
    stop()
    with sqlite3.connect(store) as db:
        db.execute('INSERT INTO recovery_drafts(id,graph_id,page_id,block_id,base,revision,content,updated_at) VALUES(?,?,?,?,?,?,?,?)',
                   (str(uuid4()), graph_id, page, block, "historical base", 0, shorter, int(time.time())))
    start()
    # Single choice removes the Earlier disclosure from tab order.
    xdo('key','Tab','Tab','Tab','Tab','Tab','Tab','Return'); pump(); shot('07-restore-confirmation')
    assert text() == current and len(snapshots()) == 1
    xdo('key','Tab','Return')
    until(lambda: text() == shorter and snapshots() == [])
    stop()
    start(); shot('08-restart-after-restore'); assert text() == shorter and snapshots() == []
    stop()
    assert query(store,'PRAGMA integrity_check') == [('ok',)]
    assert query(graph,'PRAGMA integrity_check') == [('ok',)]
    assert query(graph,'PRAGMA foreign_key_check') == []
    print('PASS: production recovery SIGKILL, grouping, Later, keep, confirmed historical restore, repeat restart and SQLite integrity', flush=True)
