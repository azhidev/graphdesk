"""Run full-App Habits regressions with synthetic IPC on Ubuntu WebKitGTK.
--native-notifications uses a production build with the synthetic fixture entry.
Other modes use Vite with watch disabled. No native build or real graph access.
"""
import json
import os
import signal
import subprocess
import sys
import tempfile
import time
import urllib.request
from pathlib import Path
import workspace_polish as h

reminders = '--reminders' in sys.argv
snooze = '--snooze' in sys.argv
native = '--native-notifications' in sys.argv
visual = native or reminders or snooze
prefix = 'habits-native-notifications' if native else 'habits-snooze' if snooze else 'habits-reminders'
out = h.ROOT / 'test-artifacts' / (prefix + '-' + time.strftime('%Y%m%d-%H%M%S'))
captures = []
NATIVE_BUILD = """
import { build, preview } from 'vite';
const outDir = process.argv[1];
await build({
  plugins: [{ name:'habits-fixture-entry', transformIndexHtml: { order:'pre', handler(html) {
    return html.replace('/src/main.ts', '/tests/webview/habits.mjs');
  } } }],
  build: { outDir, emptyOutDir:false },
});
await preview({ build:{outDir}, preview:{host:'127.0.0.1',port:5180,strictPort:true} });
"""
NATIVE_SHOTS = [
    '01-global-defaults-privacy-off', '02-positive-habit-opt-in', '03-privacy-on',
    '04-foreground-unfocused', '05-system-notifications-unavailable',
    '06-mocked-click-active-graph-due', '07-persian-rtl-dark',
]
if visual:
    out.mkdir(exist_ok=False)

tmp = Path('/tmp/opencode')
with tempfile.TemporaryFile(mode='w+') as log, tempfile.TemporaryDirectory(prefix='graphdesk-habits-', dir=tmp if tmp.is_dir() else None) as build_dir:
    script = NATIVE_BUILD if native else h.SERVER.replace('/tests/webview/workspace_polish.mjs', '/tests/webview/habits.mjs')
    server = subprocess.Popen(['node','--input-type=module','-e',script,build_dir],cwd=h.ROOT,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
    try:
        url = 'http://127.0.0.1:5180/' + ('' if native else '__workspace-polish')
        for _ in range(600 if native else 100):
            if server.poll() is not None: raise RuntimeError('Vite exited')
            try:
                with urllib.request.urlopen(url,timeout=1): break
            except OSError: time.sleep(.1)
        else: raise RuntimeError('Vite startup timeout')
        window = h.Gtk.Window(); window.set_default_size(1300,1000)
        web = h.WebKit2.WebView.new_with_context(h.WebKit2.WebContext.new_ephemeral())
        if native:
            web.get_settings().set_enable_write_console_messages_to_stdout(True)
        window.add(web); window.show_all(); web.load_uri(url + ('?native-notifications=1' if native else '?snooze=1' if snooze else '?reminders=1' if reminders else ''))
        deadline = time.monotonic()+100
        while time.monotonic()<deadline:
            outcome=h.evaluate(web,'return window.__result;')
            if outcome: break
            if visual:
                name = h.evaluate(web, 'return window.__capture;')
                if name:
                    if native and (len(captures) >= len(NATIVE_SHOTS) or name != NATIVE_SHOTS[len(captures)]):
                        raise RuntimeError('Unexpected native capture: ' + name)
                    narrow = (snooze and name == '06-persian-rtl-dark') or (native and name == '07-persian-rtl-dark')
                    if narrow:
                        window.resize(420, 950)
                        h.wait(web, 'innerWidth <= 420 && document.documentElement.scrollWidth <= innerWidth')
                        if native:
                            h.pump(.35)
                            h.evaluate(web, 'document.querySelector(".habit-notification-settings").scrollIntoView({block:"center"}); return true;')
                    if native:
                        h.wait(web, 'document.fonts.status === "loaded" && document.documentElement.scrollWidth <= innerWidth')
                    h.pump(.15)
                    width, height = window.get_size()
                    image = h.Gdk.pixbuf_get_from_window(window.get_window(), 0, 0, width, height)
                    if image is None:
                        raise RuntimeError('Screenshot capture failed')
                    path = out / (name + '.png')
                    image.savev(str(path), 'png', [], [])
                    if native:
                        viewport = h.evaluate(web, 'return [innerWidth,innerHeight];')
                        captures.append({'file': path.name, 'path': str(path.relative_to(h.ROOT)), 'synthetic_ipc': True, 'viewport': viewport})
                    else:
                        captures.append({'file': path.name, 'synthetic_ipc': True, 'viewport': [width, height]} if snooze else path.name)
                    if narrow and snooze:
                        window.resize(1300, 1000)
                        h.wait(web, 'innerWidth >= 1300')
                    h.evaluate(web, 'window.__capture = null; return true;')
            h.pump(.1)
        else: raise RuntimeError('Regression timeout at '+str(h.evaluate(web,'return window.__stage;')))
        print(json.dumps(outcome,indent=2))
        if not outcome.get('ok'):
            print(h.evaluate(web,'return {text:document.body.innerText,stage:window.__stage};'))
            raise RuntimeError('Full-App Habits fixture failed')
        if visual:
            manifest_path = out / 'manifest.json'
            if native and len(captures) != len(NATIVE_SHOTS):
                raise RuntimeError('Incomplete native screenshot set')
            build_info = {'frontend': 'Vite production build of App.svelte and its real components, with a synthetic fixture entry',
                'manifest': str(manifest_path.relative_to(h.ROOT))} if native else {}
            manifest_path.write_text(json.dumps({**outcome, **build_info, 'captures': captures,
                'webkitgtk': '.'.join(str(version()) for version in (h.WebKit2.get_major_version, h.WebKit2.get_minor_version, h.WebKit2.get_micro_version)),
                'evidence': 'Ubuntu WebKitGTK/Xvfb, compiled production UI with synthetic IPC; not native acceptance'}, indent=2) + '\n')
            print(f'Screenshots: {out.relative_to(h.ROOT)}')
        window.destroy()
    finally:
        if server.poll() is None: os.killpg(server.pid,signal.SIGTERM)
        server.wait(timeout=10)
        log.seek(0); print(log.read())
