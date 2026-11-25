"""Compiled production App, synthetic IPC. Run under Xvfb/private D-Bus."""
import os
import signal
import subprocess
import tempfile
import urllib.request
from uuid import uuid4

from workspace_polish import ROOT, SERVER, Gdk, Gtk, WebKit2, evaluate, pump, wait

out = ROOT / 'test-artifacts' / ('recovery-batch1-components-' + uuid4().hex[:6])
out.mkdir()
url = 'http://127.0.0.1:5191/__recovery-components'
script = SERVER.replace('5180', '5191').replace('__workspace-polish', '__recovery-components').replace('workspace_polish.mjs', 'writing_p1.mjs')

with tempfile.TemporaryFile(mode='w+') as log:
    server = subprocess.Popen(['node','--input-type=module','-e',script], cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
    window = None
    try:
        for _ in range(100):
            if server.poll() is not None:
                raise RuntimeError('Vite exited')
            try:
                with urllib.request.urlopen(url, timeout=1):
                    break
            except OSError:
                pump(.1)
        else:
            raise RuntimeError('Fixture startup timeout')
        window = Gtk.Window(); window.set_default_size(1300, 900)
        web = WebKit2.WebView.new_with_context(WebKit2.WebContext.new_ephemeral())
        window.add(web); window.show_all(); window.get_window().focus(Gdk.CURRENT_TIME)
        load = []
        web.connect('load-changed', lambda _, event: load.append(event))
        web.grab_focus(); web.load_uri(url)
        for _ in range(600):
            if WebKit2.LoadEvent.FINISHED in load:
                break
            pump(.2)
        else:
            raise RuntimeError('WebView did not finish loading the fixture')

        def js(code): return evaluate(web, code)
        def until(expr): return wait(web, expr)
        def key(*values):
            subprocess.run(['xdotool','key',*values], check=True, timeout=5); pump(.15)
        def shot(name):
            web.queue_draw(); pump(.8)
            Gdk.pixbuf_get_from_window(window.get_window(), 0, 0, *window.get_size()).savev(str(out/(name+'.png')), 'png', [], [])

        until('document.querySelector(".recovery-review:modal") && document.activeElement.id === "recovery-heading"')
        assert js('const d=document.querySelector(".recovery-review"); const t=d.querySelectorAll("textarea"); return t[0].value==="this is test for recovery mode" && t[1].value==="this is" && !d.querySelector(".earlier").open && d.querySelector("del").textContent.includes("test for recovery mode");')
        shot('01-desktop-light-conflict')
        key('Escape'); until('!document.querySelector(".recovery-review").open')
        assert js('return writeP1.snapshots.length===5 && document.activeElement.id!=="recovery-heading";')
        js('writeP1.appearance("fa","dark"); document.querySelector(".recovery-notice button").click(); return true;')
        window.resize(420, 840); pump(.3)
        until('innerWidth===420 && document.documentElement.dir==="rtl" && document.querySelector(".recovery-review:modal")')
        assert js('const d=document.querySelector(".recovery-review"), rows=d.querySelectorAll("textarea"); return d.scrollWidth<=d.clientWidth && rows[0].getBoundingClientRect().bottom<rows[1].getBoundingClientRect().top;')
        shot('02-narrow-persian-dark-conflict')
        js('const d=document.querySelector(".earlier"); d.open=true; d.querySelectorAll("button")[1].click(); return true;')
        assert js('return document.querySelectorAll(".versions textarea")[1].value==="this is test";')
        shot('03-earlier-snapshot-selected')
        js('document.querySelector(".comparison-actions button:nth-child(3)").click();return true;')
        until('document.querySelector("#confirm-recovery-heading").closest("dialog").open')
        shot('04-confirm-historical-restore'); key('Escape')
        assert js('return writeP1.snapshots.length===5 && writeP1.stored()[0].content==="this is test for recovery mode";')
        js('document.querySelector(".comparison-actions .safe-action").click();return true;')
        until('document.querySelector("#confirm-recovery-heading").closest("dialog").open')
        key('Tab','Return'); until('!document.querySelector(".recovery-review").open && writeP1.snapshots.length===0')
        assert js('return writeP1.stored()[0].content==="this is test for recovery mode";')
        print(f'PASS: production recovery components (synthetic IPC) — {out.relative_to(ROOT)}', flush=True)
    except BaseException:
        if window and 'shot' in locals():
            shot('failure')
        print(f'Recovery component fixture artifacts: {out.relative_to(ROOT)}', flush=True)
        raise
    finally:
        if window:
            window.destroy(); pump()
        if server.poll() is None:
            os.killpg(server.pid, signal.SIGTERM)
        server.wait(timeout=10)
        log.seek(0)
        if text := log.read():
            print(text[-2000:])
