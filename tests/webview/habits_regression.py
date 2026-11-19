"""Run the existing full-App Habits regression fixture with watch truly disabled.
Synthetic IPC / Ubuntu WebKitGTK only. No native build or real graph access.
"""
import json
import os
import signal
import subprocess
import sys
import tempfile
import time
import urllib.request
import workspace_polish as h

reminders = '--reminders' in sys.argv
out = h.ROOT / 'test-artifacts' / ('habits-reminders-' + time.strftime('%Y%m%d-%H%M%S'))
captures = []
if reminders:
    out.mkdir(exist_ok=False)

with tempfile.TemporaryFile(mode='w+') as log:
    script = h.SERVER.replace('/tests/webview/workspace_polish.mjs', '/tests/webview/habits.mjs')
    server = subprocess.Popen(['node','--input-type=module','-e',script],cwd=h.ROOT,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
    try:
        url = 'http://127.0.0.1:5180/__workspace-polish'
        for _ in range(100):
            if server.poll() is not None: raise RuntimeError('Vite exited')
            try:
                with urllib.request.urlopen(url,timeout=1): break
            except OSError: time.sleep(.1)
        else: raise RuntimeError('Vite startup timeout')
        window = h.Gtk.Window(); window.set_default_size(1300,1000)
        web = h.WebKit2.WebView.new_with_context(h.WebKit2.WebContext.new_ephemeral())
        window.add(web); window.show_all(); web.load_uri(url + ('?reminders=1' if reminders else ''))
        deadline = time.monotonic()+100
        while time.monotonic()<deadline:
            outcome=h.evaluate(web,'return window.__result;')
            if outcome: break
            if reminders:
                name = h.evaluate(web, 'return window.__capture;')
                if name:
                    h.pump(.15)
                    width, height = window.get_size()
                    image = h.Gdk.pixbuf_get_from_window(window.get_window(), 0, 0, width, height)
                    if image is None:
                        raise RuntimeError('Screenshot capture failed')
                    image.savev(str(out / (name + '.png')), 'png', [], [])
                    captures.append(name + '.png')
                    h.evaluate(web, 'window.__capture = null; return true;')
            h.pump(.1)
        else: raise RuntimeError('Regression timeout at '+str(h.evaluate(web,'return window.__stage;')))
        print(json.dumps(outcome,indent=2))
        if not outcome.get('ok'):
            print(h.evaluate(web,'return {text:document.body.innerText,stage:window.__stage};'))
            raise RuntimeError('Full-App Habits fixture failed')
        if reminders:
            (out / 'manifest.json').write_text(json.dumps({**outcome, 'captures': captures, 'evidence': 'Ubuntu WebKitGTK/Xvfb synthetic IPC; not native acceptance'}, indent=2) + '\n')
            print(f'Screenshots: {out.relative_to(h.ROOT)}')
        window.destroy()
    finally:
        os.killpg(server.pid,signal.SIGTERM); server.wait(timeout=10)
        log.seek(0); print(log.read())
