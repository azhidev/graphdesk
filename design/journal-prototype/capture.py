#!/usr/bin/python3
"""Capture the extracted Graphdesk journal prototype locally with WebKitGTK.

Usage:
  xvfb-run -a -s '-screen 0 1600x1200x24 -nolisten tcp' \
    /usr/bin/python3 design/journal-prototype/capture.py

The script serves only design/journal-prototype/offline/ on a loopback
ephemeral port, uses an ephemeral WebKit context per capture (no persisted
browser profile), drives the prototype's own DOM interactions, and writes
actual window captures plus screenshots/manifest.json.
"""
from __future__ import annotations

import functools
import hashlib
import http.server
import json
import socketserver
import threading
import time
from pathlib import Path

import gi

gi.require_version("Gtk", "3.0")
gi.require_version("Gdk", "3.0")
gi.require_version("WebKit2", "4.1")
from gi.repository import Gdk, Gtk, WebKit2  # noqa: E402

HERE = Path(__file__).resolve().parent
OFFLINE = HERE / "offline"
OUT = HERE / "screenshots"


class QuietHandler(http.server.SimpleHTTPRequestHandler):
    def log_message(self, format, *args):  # noqa: A002
        pass


def pump(predicate=None, timeout=10.0):
    end = time.time() + timeout
    while time.time() < end:
        while Gtk.events_pending():
            Gtk.main_iteration_do(False)
        if predicate and predicate():
            return True
        time.sleep(0.01)
    return False


SELECT_FIRST = """
const q = s => { const e = document.querySelector(s); if (!e) throw new Error('missing ' + s); e.click(); return e; };
q('.row.root .dot');
q('dialog [data-a="select"]');
document.querySelectorAll('.row.root')[1].querySelector('.txt').click();
"""

CAPTURES = [
    {
        "file": "01-journal-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Journal default, Outline mode, English LTR, today sample",
        "actions": [],
    },
    {
        "file": "02-journal-compact-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Compact mode, English LTR",
        "actions": ["document.querySelector('header [data-a=\"compact\"]').click()"],
    },
    {
        "file": "03-journal-rtl-desktop-fa.png",
        "viewport": (1360, 1000),
        "state": "RTL Persian layout, Outline mode",
        "actions": ["document.querySelector('header [data-a=\"lang\"]').click()"],
    },
    {
        "file": "04-journal-edit-mode-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Inline edit mode on first root block; footer Done action",
        "actions": ["document.querySelector('.row.root .copy .txt').click()"],
    },
    {
        "file": "05-journal-nested-folded-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Nested blocks with first branch collapsed (folded bullet)",
        "actions": [
            "document.querySelector('.row.root .dot').click()",
            "document.querySelector('dialog [data-a=\"fold\"]').click()",
        ],
    },
    {
        "file": "06-journal-selection-mode-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Selection mode, two selected roots including descendant rows and drag handles",
        "actions": [SELECT_FIRST],
    },
    {
        "file": "07-journal-task-filter-sheet-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Task visibility sheet",
        "actions": ["document.querySelector('.tools [data-a=\"filter\"]').click()"],
    },
    {
        "file": "08-journal-hide-completed-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Completed tasks hidden; filter button active",
        "actions": [
            "document.querySelector('.tools [data-a=\"filter\"]').click()",
            "document.querySelector('dialog [data-a=\"hide\"]').click()",
        ],
    },
    {
        "file": "09-block-options-sheet-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Block options sheet for first root block",
        "actions": ["document.querySelector('.row.root .dot').click()"],
    },
    {
        "file": "10-time-record-sheet-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Time record sheet for a recorded nested block",
        "actions": ["document.querySelector('.record').click()"],
    },
    {
        "file": "11-calendar-sheet-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Calendar month sheet with today and entry-tinted days",
        "actions": ["document.querySelector('.tools [data-a=\"calendar\"]').click()"],
    },
    {
        "file": "12-empty-day-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Focused empty day with Write your first note action",
        "actions": [
            "document.querySelector('.tools [data-a=\"calendar\"]').click()",
            "document.querySelector('dialog [data-a=\"date3\"]').click()",
        ],
    },
    {
        "file": "13-previous-days-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Previous days appended and scrolled into view (past date hue)",
        "actions": ["document.querySelector('button[data-a=\"previous\"]').click()"],
        "settle_ms": 1500,
    },
    {
        "file": "14-keyboard-actions-sheet-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Keyboard actions customization sheet",
        "actions": ["document.querySelector('footer [data-a=\"settings\"]').click()"],
    },
    {
        "file": "15-more-menu-sheet-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "More options sheet (no graph switcher or theme control in prototype)",
        "actions": ["document.querySelector('header [data-a=\"more\"]').click()"],
    },
    {
        "file": "16-gesture-guide-sheet-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Gesture guide sheet",
        "actions": [
            "document.querySelector('header [data-a=\"more\"]').click()",
            "document.querySelector('dialog [data-a=\"guide\"]').click()",
        ],
    },
    {
        "file": "17-moved-to-tomorrow-toast-desktop-en.png",
        "viewport": (1360, 1000),
        "state": "Moved first root to tomorrow with Undo toast",
        "actions": [
            "document.querySelector('.row.root .copy .txt').click()",
            "document.querySelector('footer [data-a=\"tomorrow\"]').click()",
        ],
    },
    {
        "file": "18-journal-mobile-en.png",
        "viewport": (390, 844),
        "state": "Narrow layout, English LTR, Outline mode",
        "actions": [],
    },
    {
        "file": "19-journal-mobile-compact-rtl-fa.png",
        "viewport": (390, 844),
        "state": "Narrow layout, Compact mode, RTL Persian",
        "actions": [
            "document.querySelector('header [data-a=\"compact\"]').click()",
            "document.querySelector('header [data-a=\"lang\"]').click()",
        ],
    },
    {
        "file": "20-journal-mobile-edit-mode-en.png",
        "viewport": (390, 844),
        "state": "Narrow inline edit mode and footer action bar",
        "actions": ["document.querySelector('.row.root .copy .txt').click()"],
    },
    {
        "file": "21-journal-mobile-selection-mode-en.png",
        "viewport": (390, 844),
        "state": "Narrow selection mode with count, cancel, Done and drag handles",
        "actions": [SELECT_FIRST],
    },
    {
        "file": "22-more-menu-sheet-mobile-en.png",
        "viewport": (390, 844),
        "state": "Narrow More options bottom sheet",
        "actions": ["document.querySelector('header [data-a=\"more\"]').click()"],
    },
]


def run_capture(base_url: str, spec: dict) -> dict:
    width, height = spec["viewport"]
    ctx = WebKit2.WebContext.new_ephemeral()
    window = Gtk.Window()
    window.set_default_size(width, height)
    window.move(0, 0)
    web = WebKit2.WebView.new_with_context(ctx)
    window.add(web)
    window.show_all()
    window.present()
    loaded = {"done": False, "failed": False}

    def on_load(_widget, event):
        if event == WebKit2.LoadEvent.FINISHED:
            loaded["done"] = True

    web.connect("load-changed", on_load)
    web.load_uri(base_url)
    if not pump(lambda: loaded["done"], 12):
        raise RuntimeError(f"load timeout: {spec['file']}")
    pump(timeout=0.7)

    for code in spec["actions"]:
        result = {}

        def done(widget, res):
            try:
                widget.evaluate_javascript_finish(res)
                result["ok"] = True
            except Exception as exc:  # JS exception or evaluation failure
                result["error"] = exc

        web.evaluate_javascript(code, -1, None, None, None, done)
        if not pump(lambda: "ok" in result or "error" in result, 5):
            raise RuntimeError(f"JS timeout: {spec['file']}")
        if "error" in result:
            raise RuntimeError(f"JS error in {spec['file']}: {result['error']}")
        pump(timeout=0.25)

    pump(timeout=spec.get("settle_ms", 450) / 1000.0)
    x, y = window.get_position()
    w, h = window.get_size()
    root = Gdk.get_default_root_window()
    pixbuf = Gdk.pixbuf_get_from_window(root, x, y, w, h)
    if pixbuf is None:
        raise RuntimeError(f"capture failed: {spec['file']}")
    if (pixbuf.get_width(), pixbuf.get_height()) != (width, height):
        raise RuntimeError(
            f"unexpected capture size {pixbuf.get_width()}x{pixbuf.get_height()} for {spec['file']}"
        )
    target = OUT / spec["file"]
    pixbuf.savev(str(target), "png", [], [])
    window.destroy()
    pump(timeout=0.15)
    digest = hashlib.sha256(target.read_bytes()).hexdigest()
    return {
        "file": spec["file"],
        "viewport": {"width": width, "height": height},
        "state": spec["state"],
        "actions": spec["actions"],
        "sha256": digest,
    }


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    handler = functools.partial(QuietHandler, directory=str(OFFLINE))
    server = socketserver.TCPServer(("127.0.0.1", 0), handler)
    port = server.server_address[1]
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    base_url = f"http://127.0.0.1:{port}/index.html"
    manifest = []
    try:
        for spec in CAPTURES:
            entry = run_capture(base_url, spec)
            manifest.append(entry)
            print(f"captured {entry['file']} {entry['viewport']['width']}x{entry['viewport']['height']}")
    finally:
        server.shutdown()
        server.server_close()
    manifest_path = OUT / "manifest.json"
    manifest_path.write_text(json.dumps({
        "source": "design/journal-prototype/offline/index.html (byte-identical copy of original extraction)",
        "renderer": "Ubuntu 24.04 / GTK 3 / WebKitGTK 2.52.6 / Xvfb / ephemeral WebContext",
        "note": "Actual renders of the extracted prototype. No mock or reconstructed states.",
        "captures": manifest,
    }, indent=2) + "\n")
    print(f"wrote {manifest_path} ({len(manifest)} captures)")


if __name__ == "__main__":
    main()
