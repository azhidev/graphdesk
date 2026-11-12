"""Compiled frontend + synthetic IPC captures, not native Fedora acceptance.

Uses the existing editor_flicker.py Vite/WebKitGTK approach. No native build.
Run: xvfb-run -a -s '-screen 0 1400x1100x24 -nolisten tcp' /usr/bin/python3 tests/webview/workspace_polish.py
"""
import json
import os
from pathlib import Path
import shutil
import signal
import subprocess
import tempfile
import time
import urllib.request

import gi
gi.require_version('Gtk', '3.0')
gi.require_version('Gdk', '3.0')
gi.require_version('WebKit2', '4.1')
from gi.repository import Gdk, Gtk, WebKit2

ROOT = Path(__file__).resolve().parents[2]
if shutil.disk_usage(ROOT).free < 256 * 1024 * 1024:
    raise RuntimeError('Insufficient guest space: no capture/cleanup attempted')
OUT = ROOT / 'test-artifacts' / 'workspace-polish-batch-a'
OUT.mkdir(exist_ok=True)
SERVER = """
import { createServer } from 'vite';
const server = await createServer({
  server: {host:'127.0.0.1',port:5180,strictPort:true,watch:null,hmr:false},
  optimizeDeps: {noDiscovery:true,include:['jalaali-js']},
  plugins:[{name:'workspace-polish-fixture',
  // Vite config merging ignores an inline null; set the final harness-only
  // option explicitly. Never watch build artifacts or change system limits.
  configResolved(config){config.server.watch=null;},
  configureServer(server){
    server.middlewares.use('/__workspace-polish',(_,response)=>{
      response.setHeader('Content-Type','text/html');
      response.end('<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"></head><body><script type="module" src="/tests/webview/workspace_polish.mjs"></script></body></html>');
    });
  }}],
});
await server.listen();
"""


def pump(seconds=.1):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        while Gtk.events_pending():
            Gtk.main_iteration_do(False)
        time.sleep(.01)


def evaluate(web, code):
    result = {}
    def finished(view, task, _):
        try:
            result['value'] = json.loads(view.evaluate_javascript_finish(task).to_string())
        except Exception as exc:
            result['error'] = str(exc)
    web.evaluate_javascript('JSON.stringify((()=>{' + code + '})() ?? null)', -1, None, None, None, finished, None)
    deadline = time.monotonic() + 10
    while not result and time.monotonic() < deadline:
        pump(.02)
    if 'value' not in result:
        raise RuntimeError(result.get('error', 'JavaScript evaluation timeout'))
    return result['value']


def wait(web, expression):
    for _ in range(250):
        state = evaluate(web, 'return ' + expression + ';')
        if state:
            return state
        error = evaluate(web, 'return window.polish?.error ?? null;')
        if error:
            raise RuntimeError(error)
        pump(.04)
    raise RuntimeError('Fixture timeout: ' + expression)


def action(web, name):
    evaluate(web, f"window.polish.job=null;window.polish.{name}().then(()=>window.polish.job={{done:true}},e=>window.polish.job={{done:true,error:String(e)}});return true;")
    result = wait(web, 'window.polish.job')
    if result.get('error'):
        raise RuntimeError(result['error'])
    pump(.15)


manifest = []
checks = []


def capture(window, web, name):
    # DOM readiness can precede the initial WebKit paint under Xvfb.
    pump(.35)
    dimensions = evaluate(web, 'return {width:innerWidth,height:innerHeight,overflow:document.documentElement.scrollWidth>innerWidth,bodyOverflow:document.body.scrollWidth>innerWidth};')
    if dimensions['overflow'] or dimensions['bodyOverflow']:
        raise RuntimeError('Horizontal viewport overflow: ' + name)
    pixbuf = Gdk.pixbuf_get_from_window(window.get_window(), 0, 0, *window.get_size())
    if pixbuf is None:
        raise RuntimeError('Capture failed: ' + name)
    pixbuf.savev(str(OUT / (name + '.png')), 'png', [], [])
    manifest.append({'file':name + '.png','viewport':[dimensions['width'],dimensions['height']],
                     'evidence':'Actual compiled App.svelte, synthetic IPC, Ubuntu WebKitGTK/Xvfb — not native Fedora'})
    print('CAPTURE', name, dimensions)


if __name__ == '__main__':
  with tempfile.TemporaryFile(mode='w+') as log:
    server = subprocess.Popen(['node','--input-type=module','-e',SERVER],cwd=ROOT,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
    try:
        url = 'http://127.0.0.1:5180/__workspace-polish'
        for _ in range(100):
            if server.poll() is not None:
                raise RuntimeError('Vite exited')
            try:
                with urllib.request.urlopen(url,timeout=1):
                    break
            except OSError:
                time.sleep(.1)
        else:
            raise RuntimeError('Vite did not start')
        for narrow, section in [(False,'journal'),(False,'habits'),(True,'journal'),(True,'habits')]:
            width = 420 if narrow else 1300
            query = '?lang=fa&theme=dark' if narrow else '?lang=en&theme=light'
            window = Gtk.Window()
            window.set_default_size(width,1000)
            web = WebKit2.WebView.new_with_context(WebKit2.WebContext.new_ephemeral())
            web.get_settings().set_enable_write_console_messages_to_stdout(True)
            window.add(web)
            window.show_all()
            window.move(0,0)
            window.get_window().focus(Gdk.CURRENT_TIME)
            web.grab_focus()
            web.load_uri(url+query)
            wait(web, 'window.polish?.ready')
            if section == 'habits':
                action(web,'habits')
            name = {(False,'journal'):'01-journal-en-light', (False,'habits'):'02-habits-en-light',
                    (True,'journal'):'03-journal-fa-dark-narrow', (True,'habits'):'04-habits-fa-dark-narrow'}[narrow,section]
            capture(window,web,name)
            if not narrow and section=='habits':
                action(web,'tasks'); capture(window,web,'05-tasks-en-light')
                action(web,'settings'); capture(window,web,'06-settings-en-light')
                evaluate(web,'window.polish.closeSettings();return true;'); pump()
                action(web,'search'); capture(window,web,'07-search-en-light')
            if narrow and section=='habits':
                action(web,'form'); capture(window,web,'08-habit-dialog-fa-dark-narrow')
            if not narrow and section=='journal':
                action(web,'statusFailure')
            checks.extend(evaluate(web,'return window.polish.checks;'))
            window.destroy()
            pump()
        (OUT/'manifest.json').write_text(json.dumps({'captures':manifest,'checks':checks},ensure_ascii=False,indent=2)+'\n')
        print(f'{len(checks)} focused compiled-frontend assertions passed; {len(manifest)} captures.')
    finally:
        os.killpg(server.pid,signal.SIGTERM)
        server.wait(timeout=10)
        log.seek(0)
        print(log.read())
