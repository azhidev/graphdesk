"""M12.1 production WebKitGTK / real IPC, using only the smoke runner's disposable profile."""
from datetime import date, timedelta
import json
import sqlite3
import time
from uuid import uuid4

from gi.repository import Gdk, Gtk


def run(work, start, close, click, paste, xdo, pump, shot, app):
    def boot():
        window = start()
        pump(1.5)  # Allow the restarted WebView to paint production assets and reopen the graph.
        return window

    def pixel(x, y):
        return tuple(Gdk.pixbuf_get_from_window(Gdk.get_default_root_window(), x, y, 1, 1).get_pixels()[:3])

    def press(x, y):
        xdo('mousemove', x, y)
        pump(.12)
        xdo('click', 1)
        pump(.35)

    def open_recovery():
        clear = pixel(360, 600)
        for _ in range(4):
            press(817, 26)
            if pixel(360, 600) != clear:
                return
        shot('recovery-panel-not-open')
        raise AssertionError('recovery panel did not open')

    def restore():
        open_recovery()
        press(540, 350)

    boot()
    graph, = (work / 'data').rglob('GraphDesk Demo.sqlite3')

    def query(sql, args=(), *, path=graph):
        with sqlite3.connect(path) as db:
            return db.execute(sql, args).fetchall()

    def expect(sql, expected, args=(), *, path=graph):
        for _ in range(100):
            actual = query(sql, args, path=path)
            if actual == expected:
                pump(.15)
                return
            pump(.08)
        shot('failure')
        raise AssertionError((sql, actual, expected))

    def stop():
        for _ in range(5):
            close()
            if app().poll() is not None:
                assert app().returncode == 0
                return
        raise AssertionError('app did not close normally')

    def keys(*chords):
        xdo('key', '--clearmodifiers', *chords)
        pump(.15)

    def selection():
        clipboard = Gtk.Clipboard.get(Gdk.SELECTION_CLIPBOARD)
        clipboard.set_text('no selection', -1)
        keys('ctrl+c')
        return clipboard.wait_for_text()

    (block, page, day), = query('SELECT b.id,b.page_id,j.date FROM blocks b JOIN journals j ON j.page_id=b.page_id')
    (graph_id,), = query('SELECT id FROM graph_identity')
    store = graph.parent.parent / 'recovery' / (graph_id + '.sqlite3')
    text = 'SELECT content FROM blocks WHERE id=?'
    drafts = 'SELECT id FROM recovery_drafts ORDER BY id'
    history = 'SELECT DISTINCT content FROM recovery_history ORDER BY content'
    persisted = 'Persisted English / فارسی'
    click(520, 194); keys('ctrl+a'); paste(persisted, settle=.01); stop()
    expect(text, [(persisted,)], (block,)); expect(drafts, [], path=store)
    for _ in range(2):
        boot(); expect(drafts, [], path=store); shot('01-normal-restart'); stop()

    def seed(content, age=0, captured=False):
        snapshot = str(uuid4())
        revision, = query('SELECT revision FROM block_revisions WHERE block_id=?', (block,))
        with sqlite3.connect(store) as db:
            db.execute('INSERT INTO recovery_drafts(id,graph_id,page_id,block_id,base,revision,content,updated_at,stream_id,generation) VALUES(?,?,?,?,?,?,?,?,?,?)',
                       (snapshot, graph_id, page, block, 'ambiguous base', revision[0] - 1 if captured else 0, content,
                        int(time.time()) - age, str(uuid4()) if captured else None, 1 if captured else None))
        return snapshot

    legacy_identical = seed(persisted)
    seed(persisted, captured=True)
    boot(); expect(drafts, [(legacy_identical,)], path=store); shot('02-identical-is-quiet'); stop()
    # A real writer lock forces capture into private storage without committing the text.
    recovered = 'Shorter recovered draft'
    boot()
    lock = sqlite3.connect(graph, isolation_level=None)
    lock.execute('BEGIN IMMEDIATE')
    try:
        click(520, 194); keys('ctrl+a'); paste(recovered, settle=.01)
        expect('SELECT content FROM recovery_drafts WHERE stream_id IS NOT NULL', [(recovered,)], path=store)
        app().kill(); assert app().wait(timeout=10) == -9
    finally:
        lock.execute('ROLLBACK'); lock.close()
    older = seed('Older meaningful draft', age=20)
    seed(recovered, age=10)  # identical capture should not create an extra option
    before = query(drafts, path=store)
    boot(); shot('03-recovery-indicator')
    open_recovery(); shot('04-recovery-panel')
    keys('Escape'); assert query(drafts, path=store) == before
    restore()
    expect(text, [(recovered,)], (block,))
    expect(history, sorted([(persisted,), (recovered,)]), path=store)
    assert (older,) in query(drafts, path=store)
    shot('05-recovery-applied-undo')
    click(1230, 963)
    expect(text, [(persisted,)], (block,)); stop()

    # Lose the frontend immediately after a new canonical commit. A restart
    # must retain both versions, even though no toast/timer survives the crash.
    crash_content = 'Recovered before crash'
    seed(crash_content)
    boot(); restore()
    deadline = time.monotonic() + 10
    while query(text, (block,)) != [(crash_content,)]:
        assert time.monotonic() < deadline, 'recovery did not commit before crash trial'
        pump(.02)
    app().kill(); assert app().wait(timeout=10) == -9
    boot(); expect(text, [(crash_content,)], (block,))
    assert (persisted,) in query(history, path=store)
    click(95, 941); shot('05b-history-after-crash'); keys('Escape'); stop()

    # An actual intervening save makes the toast's expected revision stale.
    seed('Second restored draft')
    boot(); restore()
    expect(text, [('Second restored draft',)], (block,))
    click(550, 194); keys('ctrl+a'); paste(persisted)
    expect(text, [(persisted,)], (block,))
    click(1211, 954)
    expect(text, [(persisted,)], (block,))
    assert (crash_content,) in query(history, path=store)
    shot('05c-undo-stale'); stop()

    # Countdown expiry must leave the history table byte-for-byte unchanged.
    seed('Expiry trial')
    boot(); restore()
    expect(text, [('Expiry trial',)], (block,))
    copies = query('SELECT * FROM recovery_history ORDER BY id', path=store)
    pump(10.3); shot('05d-expired-undo'); click(1211, 954)
    assert query('SELECT * FROM recovery_history ORDER BY id', path=store) == copies
    assert query(text, (block,)) == [('Expiry trial',)]
    click(550, 194); keys('ctrl+a'); paste(persisted); expect(text, [(persisted,)], (block,)); stop()

    # Editor interaction baseline in the same disposable graph.
    boot(); xdo('mousemove', 1200, 500); shot('06-borderless-inactive')
    click(555, 194); keys('ctrl+a'); shot('07-borderless-active-selection'); assert selection() == persisted
    roots = 'SELECT content FROM blocks WHERE page_id=? AND parent_id IS NULL ORDER BY position'
    keys('End', 'Return')
    expect(roots, [(persisted,), ('',)], (page,))
    paste('Sibling')
    expect(roots, [(persisted,), ('Sibling',)], (page,))
    (sibling,), = query('SELECT id FROM blocks WHERE content=?', ('Sibling',))
    keys('End', 'Return')
    expect(roots, [(persisted,), ('Sibling',), ('',)], (page,))
    paste('Child')
    expect(roots, [(persisted,), ('Sibling',), ('Child',)], (page,))
    keys('Tab')
    expect('SELECT parent_id FROM blocks WHERE content=?', [(sibling,)], ('Child',))
    click(515, 226); keys('ctrl+a', 'Alt+Up')
    expect(roots, [('Sibling',), (persisted,)], (page,))
    expect('SELECT parent_id FROM blocks WHERE content=?', [(sibling,)], ('Child',))
    assert selection() == 'Sibling'
    shot('08-subtree-reordered'); keys('ctrl+z'); expect(roots, [(persisted,), ('Sibling',)], (page,))
    keys('ctrl+shift+z'); expect(roots, [('Sibling',), (persisted,)], (page,))
    for status in ('todo', 'doing', 'done', None):
        keys('ctrl+Return'); expect('SELECT task_status FROM blocks WHERE id=?', [(status,)], (sibling,))
        shot(f'09-task-{status or "normal"}')
    keys('ctrl+z'); expect('SELECT task_status FROM blocks WHERE id=?', [('done',)], (sibling,))
    keys('ctrl+shift+z'); expect('SELECT task_status FROM blocks WHERE id=?', [(None,)], (sibling,))
    keys('ctrl+Return'); expect('SELECT task_status FROM blocks WHERE id=?', [('todo',)], (sibling,))
    click(65, 195); shot('10-tasks-view')
    click(65, 120); click(1091, 136); click(530, 194); shot('11-empty-journal-focused')
    next_day = (date.fromisoformat(day) + timedelta(days=1)).isoformat()
    expect('SELECT date FROM journals WHERE date=?', [], (next_day,)); stop()

    prefs = work / 'config' / 'org.graphdesk.desktop' / 'preferences.json'
    prefs.write_text(json.dumps({'language':'fa','theme':'dark','calendar':'gregorian','search_mode':'original'}))
    prefs.chmod(0o600)
    boot(); shot('12-persian-rtl-dark'); stop()
    expect('PRAGMA integrity_check', [('ok',)]); expect('PRAGMA foreign_key_check', [])
    expect('PRAGMA integrity_check', [('ok',)], path=store)
    print('PASS: M12.1 production WebKitGTK / IPC / disposable SQLite', flush=True)
