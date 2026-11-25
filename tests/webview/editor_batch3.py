"""Production assets, native XTest input, real IPC and disposable SQLite."""
import json
import sqlite3
from datetime import date, timedelta

from gi.repository import Gdk, Gtk


def run(work, start, close, click, paste, xdo, pump, shot, app):
    start()
    graph, = (work / 'data').rglob('GraphDesk Demo.sqlite3')

    def query(sql, args=(), path=graph):
        with sqlite3.connect(path) as db:
            return db.execute(sql, args).fetchall()

    def expect(sql, expected, args=(), path=graph):
        for _ in range(100):
            if path.exists():
                observed = query(sql, args, path)
                if observed == expected:
                    pump(.15)
                    return
            pump(.08)
        raise AssertionError((sql, observed if path.exists() else None, expected))

    def keys(*keys):
        xdo('key', '--clearmodifiers', *keys); pump(.15)

    def finish():
        for _ in range(5):
            close()
            if app().poll() is not None:
                assert app().returncode == 0
                return
            pump(.4)
        raise AssertionError('app did not close normally')

    def copy():
        clipboard = Gtk.Clipboard.get(Gdk.SELECTION_CLIPBOARD)
        clipboard.set_text('no native selection', -1)
        keys('ctrl+c')
        return clipboard.wait_for_text()

    def next_day():
        click(1090, 136)

    today, = (date.fromisoformat(row[0]) for row in query('SELECT date FROM journals'))
    day1, day2 = ((today + timedelta(days=n)).isoformat() for n in (1, 2))
    outline = 'SELECT b.content FROM blocks b JOIN journals j ON b.page_id=j.page_id WHERE j.date=? ORDER BY b.position'
    inspect = 'SELECT date FROM journals WHERE date>? ORDER BY date'
    (graph_id,), = query('SELECT id FROM graph_identity')
    store = graph.parent.parent / 'recovery' / (graph_id + '.sqlite3')

    next_day(); shot('01-empty-journal'); next_day(); shot('02-second-empty-date')
    click(525, 194); shot('03-inline-focused'); expect(inspect, [], (today.isoformat(),))
    # A post-acknowledgement insertion and clipboard check prove that the
    # newly saved note still owns the native input and logical selection.
    raw = 'English / فارسی xyz'
    paste(raw, settle=.02)
    expect(outline, [(raw,)], (day2,)); shot('05-first-note-acknowledged')
    keys('Left', 'exclam'); expect(outline, [('English / فارسی xy!z',)], (day2,))
    keys('ctrl+a'); assert copy() == 'English / فارسی xy!z'
    keys('ctrl+End', 'Return'); expect(outline, [('English / فارسی xy!z',), ('',)], (day2,))
    (first,), = query('SELECT id FROM blocks WHERE content=?', ('English / فارسی xy!z',))
    click(555, 194); keys('Home', 'Right', 'ctrl+Return')
    task = 'SELECT task_status FROM blocks WHERE id=?'
    expect(task, [('todo',)], (first,)); shot('06-quick-task')
    keys('ctrl+Return'); keys('ctrl+z'); expect(task, [(None,)], (first,))
    keys('ctrl+shift+z'); expect(task, [('todo',)], (first,))
    click(53, 194); shot('07-tasks-view'); keys('Alt+Left'); pump(.5)

    # The untouched preceding date is still missing. Grab a real writer lock
    # on the disposable graph and force-stop only after the private copy exists.
    click(1030, 136); expect(inspect, [(day2,)], (today.isoformat(),))
    unfinished = 'یادداشت بازیابی English'
    lock = sqlite3.connect(graph, isolation_level=None)
    lock.execute('BEGIN IMMEDIATE')
    try:
        click(530, 194); paste(unfinished, settle=.02)
        expect('SELECT journal_date,content FROM pending_journal_notes', [(day1, unfinished)], path=store)
        shot('04-inline-first-note')
        assert query(inspect, (today.isoformat(),)) == [(day2,)]
        app().kill(); assert app().wait(timeout=10) == -9
    finally:
        lock.execute('ROLLBACK'); lock.close()

    start(); shot('08-restart-recovery'); expect(outline, [('English / فارسی xy!z',), ('',)], (day2,))
    assert query(inspect, (today.isoformat(),)) == [(day2,)]
    assert query('SELECT journal_date,content FROM pending_journal_notes', path=store) == [(day1, unfinished)]
    # Open the explicit review flow; restart alone must not save it.
    click(170, 170); shot('09-recovered-first-note-review')
    assert copy() != unfinished  # no selection yet
    keys('ctrl+a'); assert copy() == unfinished
    assert query(inspect, (today.isoformat(),)) == [(day2,)]

    # Explicit discard is not part of the crash fixture. Cancel the confirmation
    # by saving the reviewed original (rather than silently discarding it).
    keys('Tab', 'Return'); expect(outline, [(unfinished,)], (day1,))
    expect('SELECT content FROM pending_journal_notes', [], path=store)
    keys('ctrl+p'); paste('Welcome'); keys('Return'); pump(.5)
    shot('10-expanded-and-ordinary'); click(430, 194); shot('11-collapsed')
    click(525, 194); keys('ctrl+Return'); shot('12-collapsed-task'); finish()
    prefs = work / 'config' / 'org.graphdesk.desktop' / 'preferences.json'
    prefs.write_text(json.dumps({'language':'fa','theme':'dark','calendar':'gregorian','search_mode':'original'}))
    prefs.chmod(0o600)
    start(); keys('ctrl+p'); paste('Welcome'); keys('Return'); pump(.5)
    click(870, 194); shot('13-persian-dark'); finish()
    assert query('PRAGMA integrity_check') == [('ok',)] and query('PRAGMA foreign_key_check') == []
    print('Editor Batch 3 production WebView/SQLite smoke passed')
