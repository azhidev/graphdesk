"""Production assets, native XTest input, real IPC and disposable SQLite."""
import sqlite3
from uuid import uuid4

from gi.repository import Gdk, Gtk

from smoke import persian_normalize


def run(work, start, close, click, paste, xdo, pump, shot, app):
    start()
    graph, = (work / 'data').rglob('GraphDesk Demo.sqlite3')

    def query(sql, args=()):
        with sqlite3.connect(graph) as db:
            return db.execute(sql, args).fetchall()

    def finish():
        for _ in range(5):
            close()
            if app().poll() is not None:
                assert app().returncode == 0
                return
            pump(.4)
        raise AssertionError('app did not close normally')

    def keys(*values):
        xdo('key', '--clearmodifiers', *values); pump(.2)

    def expect(sql, expected, args=()):
        for _ in range(75):
            observed = query(sql, args)
            if observed == expected:
                pump(.15)
                return
            pump(.1)
        raise AssertionError((sql, observed, expected))

    def selected_text(*movement):
        clipboard = Gtk.Clipboard.get(Gdk.SELECTION_CLIPBOARD)
        clipboard.set_text('no native selection', -1)
        keys(*movement, 'ctrl+c')
        return clipboard.wait_for_text()

    (first, journal), = query('SELECT b.id,b.page_id FROM blocks b JOIN journals j ON j.page_id=b.page_id')
    empty, following, task = [str(uuid4()) for _ in range(3)]
    base = 'English / فارسی'
    successor = 'سلام English'
    finish()
    with sqlite3.connect(graph) as db:
        db.create_function('persian_normalize', 1, persian_normalize, deterministic=True)
        db.execute('UPDATE blocks SET content=? WHERE id=?', (base, first))
        db.executemany('INSERT INTO blocks(id,page_id,position,content,task_status) VALUES(?,?,?,?,?)', [
            (empty, journal, 1, 'xy', None), (following, journal, 2, successor, None), (task, journal, 3, '', 'todo')])
        for title in ('Batch Link Alpha', 'Batch Link Beta', 'Batch Link فارسی'):
            db.execute('INSERT INTO pages(id,title,title_key) VALUES(?,?,?)', (str(uuid4()), title, title.lower()))

    content = 'SELECT content FROM blocks WHERE id=?'
    count = 'SELECT count(*) FROM blocks WHERE page_id=?'
    start(); shot('00-seeded')
    click(505, 193); keys('Home', 'Right', 'Right'); shot('01-native-caret')
    keys('End'); paste(' [[Batch Link'); shot('02-autocomplete-first')
    keys('Down'); shot('03-autocomplete-next'); keys('Up', 'Return')
    expect(content, [(base + ' [[Batch Link Alpha]]',)], (first,))
    expect(count, [(4,)], (journal,)); shot('04-accepted-dismissed')
    keys('End'); paste(' [[Batch Link B')
    expect(content, [(base + ' [[Batch Link Alpha]] [[Batch Link B',)], (first,))
    keys('Escape'); shot('05-escape-preserves-text')
    assert selected_text('ctrl+a') == base + ' [[Batch Link Alpha]] [[Batch Link B'
    keys('ctrl+End', 'e'); shot('06-click-suggestion')
    click(535, 229)
    expect(content, [(base + ' [[Batch Link Alpha]] [[Batch Link Beta]]',)], (first,))

    click(490, 260); keys('Home', 'Delete', 'Delete')
    expect(content, [('',)], (empty,))
    keys('Delete'); expect(content, [], (empty,))
    shot('07-forward-delete-focus')
    assert selected_text('ctrl+shift+End') == successor
    keys('ctrl+z'); expect(content, [('',)], (empty,))
    keys('ctrl+shift+z'); expect(content, [], (empty,))
    click(525, 293); keys('BackSpace'); expect(content, [], (task,))
    shot('08-task-backspace-focus')
    assert selected_text('ctrl+shift+End') == successor
    keys('ctrl+z'); expect('SELECT task_status FROM blocks WHERE id=?', [('todo',)], (task,))
    keys('ctrl+shift+z'); expect(content, [], (task,))

    # Open a page through the regular switcher; editor, search and modal focus
    # must all route history the same way without producing duplicate entries.
    keys('ctrl+p'); paste('Welcome'); keys('Return'); pump(.4)
    keys('Alt+Left'); pump(.4); shot('09-back-from-page')
    click(510, 260); keys('Alt+Right'); pump(.4); shot('10-forward-from-editor')
    keys('ctrl+k'); keys('Alt+Left'); pump(.4); shot('11-back-from-search')
    keys('ctrl+p'); keys('Alt+Right'); shot('12-modal-guards-history'); keys('Escape')
    keys('Alt+Right'); pump(.4); shot('13-forward-after-modal')
    finish()
    assert query('PRAGMA integrity_check') == [('ok',)] and query('PRAGMA foreign_key_check') == []
    print('Editor Batch 2 production WebView/SQLite smoke passed')
