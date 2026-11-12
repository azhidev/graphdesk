"""Batch B: actual compiled App + synthetic IPC / Ubuntu WebKitGTK, not Fedora.
Uses the existing no-watch harness, XTest keyboard/wheel, no native builds.
"""
import json
import os
import signal
import subprocess
import tempfile
import time
import urllib.request
import workspace_polish as h
from workspace_polish import Gdk, Gtk, WebKit2, evaluate, pump, wait

OUT = h.ROOT / 'test-artifacts' / ('habits-batch-b-' + time.strftime('%Y%m%d-%H%M%S'))
OUT.mkdir(exist_ok=False)
h.OUT = OUT
SERVER = h.SERVER.replace('/tests/webview/workspace_polish.mjs', '/tests/webview/habits_interactions.mjs')


def action(web, name, arg=''):
    evaluate(web, f"window.batch.job=null;window.batch.{name}({arg}).then(()=>window.batch.job={{done:true}},e=>window.batch.job={{done:true,error:String(e),stack:e.stack}});return true;")
    result = wait(web, 'window.batch.job')
    if result.get('error'):
        raise RuntimeError(str(result))
    pump(.1)


def keys(*args):
    subprocess.run(['xdotool', *map(str,args)],check=True,timeout=5)
    pump(.2)


def resize(window, width):
    window.resize(width,1000); pump(.5)


with tempfile.TemporaryFile(mode='w+') as log:
    server = subprocess.Popen(['node','--input-type=module','-e',SERVER],cwd=h.ROOT,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
    web = None
    try:
        url='http://127.0.0.1:5180/__workspace-polish'
        for _ in range(100):
            if server.poll() is not None:
                raise RuntimeError('Vite exited')
            try:
                with urllib.request.urlopen(url,timeout=1): break
            except OSError: time.sleep(.1)
        else: raise RuntimeError('Vite startup timeout')
        all_checks=[]
        for fa in (False,True):
            window=Gtk.Window(); window.set_default_size(420 if fa else 1300,1000)
            web=WebKit2.WebView.new_with_context(WebKit2.WebContext.new_ephemeral())
            window.add(web); window.show_all(); window.move(0,0)
            window.get_window().focus(Gdk.CURRENT_TIME); web.grab_focus()
            web.load_uri(url+('?lang=fa&theme=dark' if fa else '?lang=en&theme=light'))
            wait(web,'window.batch?.ready'); action(web,'start'); action(web,'menu')
            keys('key','Down'); action(web,'menuCheck')
            h.capture(window,web,'06-narrow-rtl-menu' if fa else '01-desktop-row-menu')
            keys('key','Down'); action(web,'menuIndex','1')
            keys('key','End'); action(web,'menuIndex','3')
            keys('key','Home'); action(web,'menuIndex','0')
            keys('key','Escape'); action(web,'menuClosed')
            keys('key','Down'); keys('key','Tab'); action(web,'menuTabbed')
            action(web,'create')
            h.capture(window,web,'03-narrow-fa-dark-panel' if fa else '02-desktop-habit-panel')
            if fa:
                # Real Tab navigation must scroll both final actions into view.
                for _ in range(35):
                    if evaluate(web,"return document.activeElement===document.querySelector('.habit-surface .form-actions button');"): break
                    keys('key','Tab')
                action(web,'bottom'); keys('key','Tab'); action(web,'bottomCancel')
                # Wheel reaches the same bottom, without scrollIntoView.
                keys('mousemove',210,650); keys('click','--repeat',30,'--delay',20,5)
                h.capture(window,web,'04-narrow-fa-dark-bottom-actions')
                action(web,'dirty'); h.capture(window,web,'08-narrow-dirty-discard'); action(web,'keep'); action(web,'closeDraft')
            else:
                action(web,'desktopTabStart'); keys('key','Tab'); action(web,'desktopTabEnd')
                action(web,'dirty'); h.capture(window,web,'07-dirty-discard')
                resize(window,420); action(web,'guardOnTop')
                resize(window,1300); action(web,'guardOnTop'); action(web,'keep')
                action(web,'switchGuard'); action(web,'outsideGuard'); action(web,'closeDraft')
                action(web,'history'); h.capture(window,web,'05-history-voided'); action(web,'correction'); action(web,'rowArchive'); action(web,'edit')
                action(web,'compact'); action(web,'compactGeometry'); h.capture(window,web,'09-desktop-event-panel')
                action(web,'pendingConversion')
                resize(window,420); action(web,'retained','true')
                resize(window,1300); action(web,'retained','false')
                action(web,'expand'); action(web,'confirmation'); action(web,'removeRow')
                action(web,'uncertain'); h.capture(window,web,'10-unacknowledged-mutation')
                resize(window,420); resize(window,1300); action(web,'retry')
                action(web,'anchorRemoval')
                action(web,'reconciliation')
            all_checks.extend(evaluate(web,'return window.batch.checks;'))
            window.destroy(); pump(); web=None
        (OUT/'manifest.json').write_text(json.dumps({'evidence':'Synthetic compiled-frontend / Ubuntu WebKitGTK — not native Fedora acceptance','checks':all_checks,'captures':h.manifest},ensure_ascii=False,indent=2)+'\n')
        print(f'PASS {len(all_checks)} focused compiled-frontend assertions; {len(h.manifest)} captures: {OUT}')
    except Exception:
        if web:
            # Read-only diagnostics: never attempt another artifact write after
            # a possible storage/capture failure. Earlier captures stay intact.
            print(evaluate(web,"return {checks:window.batch?.checks,active:document.activeElement?.outerHTML,menus:[...document.querySelectorAll('[role=menu]')].map(el=>el.outerHTML),body:document.querySelector('.habit-surface')?.outerHTML};"))
        raise
    finally:
        os.killpg(server.pid,signal.SIGTERM); server.wait(timeout=10)
        log.seek(0); print(log.read())
