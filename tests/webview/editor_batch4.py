"""Production assets, real SQLite/IPC, and XTest keyboard input on Xvfb."""
import json
import sqlite3
from uuid import uuid4

from gi.repository import Gdk, Gtk

from smoke import persian_normalize


def run(work, start, close, click, paste, xdo, pump, shot, app):
    def keys(*values):
        xdo('key', '--clearmodifiers', *values)
        pump(.25)

    def finish():
        for _ in range(5):
            close()
            if app().poll() is not None:
                assert app().returncode == 0
                return
            pump(.4)
        raise AssertionError('app did not close normally')

    def selection(*movement):
        clipboard = Gtk.Clipboard.get(Gdk.SELECTION_CLIPBOARD)
        clipboard.set_text('no selection', -1)
        keys(*movement, 'ctrl+c')
        return clipboard.wait_for_text()

    def find(text):
        keys('ctrl+k', 'ctrl+a'); paste(text); pump(.5)

    start()
    graph, = (work / 'data').rglob('GraphDesk Demo.sqlite3')
    finish()
    page, first, child, grandchild, other = [str(uuid4()) for _ in range(5)]
    parent_text = 'Alpha Development / برنامه‌ريزي English'
    child_text = 'Development nested child'
    with sqlite3.connect(graph) as db:
        db.create_function('persian_normalize', 1, persian_normalize, deterministic=True)
        db.execute("INSERT INTO pages(id,title,title_key) VALUES(?,'Development','development')", (page,))
        db.executemany('INSERT INTO blocks(id,page_id,parent_id,position,content,task_status) VALUES(?,?,?,?,?,?)', [
            (first, page, None, 0, parent_text, 'todo'), (child, page, first, 0, child_text, None),
            (grandchild, page, child, 0, 'Nested leaf', None), (other, page, None, 1, 'Unrelated root', None)])
    prefs = work / 'config' / 'org.graphdesk.desktop' / 'preferences.json'
    def appearance(language, theme):
        prefs.write_text(json.dumps({'language':language,'theme':theme,'calendar':'gregorian','search_mode':'persian'}))
        prefs.chmod(0o600)

    appearance('en','light'); start()
    find('velop'); shot('01-english-infix')
    find('Development'); shot('02-exact-title-first'); keys('Down'); shot('03-ranked-active-block')
    keys('Return')
    # Either exact block may have higher BM25; in both cases native block
    # selection must address that source, not the exact-title heading.
    assert selection('ctrl+a') in (parent_text, child_text)
    find('velop'); keys('Escape')
    click(530, 194)
    keys('Home','Right','Right','ctrl+shift+bracketleft'); shot('04-keyboard-collapsed')
    assert selection('shift+Right') == 'p'
    keys('ctrl+shift+bracketleft','ctrl+shift+bracketright'); shot('05-keyboard-expanded')
    assert selection() == 'p'
    finish()

    appearance('fa','dark'); start()
    find('امه'); shot('06-persian-infix-rtl'); keys('Return')
    assert selection('ctrl+a') == parent_text
    keys('ctrl+shift+bracketleft'); shot('07-rtl-keyboard-collapsed')
    keys('ctrl+shift+bracketright'); shot('08-rtl-keyboard-expanded')
    assert selection() == parent_text
    finish()
    with sqlite3.connect(graph) as db:
        assert db.execute('PRAGMA integrity_check').fetchall() == [('ok',)]
        assert db.execute('PRAGMA foreign_key_check').fetchall() == []
        assert db.execute('SELECT content,task_status FROM blocks WHERE id=?',(first,)).fetchone() == (parent_text,'todo')
    print('Editor Batch 4 production WebView/SQLite smoke passed')
