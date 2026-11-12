"""Limited event-surface correction, synthetic compiled frontend / Ubuntu WebKitGTK.
Two App captures only. Short-form probes are infrastructure tests, not app features.
"""
import json
import os
import signal
import subprocess
import tempfile
import time
import urllib.request
import workspace_polish as h

OUT=h.ROOT/'test-artifacts'/('habits-surface-followup-'+time.strftime('%Y%m%d-%H%M%S'))
OUT.mkdir(exist_ok=False); h.OUT=OUT
checks=[]
def check(value,label):
    if not value: raise AssertionError(label)
    checks.append(label)
def action(web,name,arg=''):
    h.evaluate(web,f"window.batch.job=null;window.batch.{name}({arg}).then(()=>window.batch.job={{done:true}},e=>window.batch.job={{done:true,error:String(e)}});return true;")
    result=h.wait(web,'window.batch.job')
    if result.get('error'): raise RuntimeError(str(result))
def key(value):
    subprocess.run(['xdotool','key',value],check=True,timeout=5); h.pump(.15)
def resize(window,width,height=1000):
    window.resize(width,height); h.pump(.4)
def create(url,width=1300,height=1000):
    window=h.Gtk.Window();window.set_default_size(width,height)
    web=h.WebKit2.WebView.new_with_context(h.WebKit2.WebContext.new_ephemeral())
    window.add(web);window.show_all();window.move(0,0);window.get_window().focus(h.Gdk.CURRENT_TIME);web.grab_focus();web.load_uri(url)
    return window,web

with tempfile.TemporaryFile(mode='w+') as log:
    script=h.SERVER.replace('/tests/webview/workspace_polish.mjs','/tests/webview/habits_surface_followup.mjs')
    server=subprocess.Popen(['node','--input-type=module','-e',script],cwd=h.ROOT,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
    try:
        url='http://127.0.0.1:5180/__workspace-polish'
        for _ in range(100):
            if server.poll() is not None: raise RuntimeError('Vite exited')
            try:
                with urllib.request.urlopen(url,timeout=1): break
            except OSError: time.sleep(.1)
        else: raise RuntimeError('Vite startup timeout')
        for fa in (False,True):
            window,web=create(url+('?lang=fa&theme=dark' if fa else ''),420 if fa else 1300)
            h.wait(web,'window.batch?.ready');action(web,'start');action(web,'compact')
            if not fa:
                h.capture(window,web,'01-desktop-full-event-panel')
                action(web,'eventDismissal');action(web,'pendingConversion')
                resize(window,420);action(web,'retained','true');resize(window,1300);action(web,'retained','false')
                action(web,'expand');action(web,'confirmation');action(web,'uncertain')
                resize(window,420);resize(window,1300);action(web,'retry');action(web,'reconciliation')
            else:
                for _ in range(35):
                    if h.evaluate(web,"return document.activeElement===document.querySelector('.habit-surface .form-actions button');"): break
                    key('Tab')
                action(web,'eventBottom');key('Tab');action(web,'eventBottomCancel')
                subprocess.run(['xdotool','mousemove','210','650','click','--repeat','25','--delay','20','5'],check=True,timeout=5);h.pump(.3)
                h.capture(window,web,'02-narrow-fa-dark-event-bottom')
                action(web,'eventDismissal')
            checks.extend(h.evaluate(web,'return window.batch.checks;'));window.destroy();h.pump()
        # Existing WorkflowSurface, but genuinely short synthetic form content.
        for height in (1000,200):
            window,web=create(url+'?short=1',1300,height);h.wait(web,'window.shortReady')
            h.evaluate(web,'window.shortProbe.open();return true;')
            h.wait(web,"document.querySelector('.habit-surface[open]:not(.measuring)')!==null")
            floating=h.evaluate(web,"return document.querySelector('.habit-surface').classList.contains('compact');")
            check(floating==(height==1000),'short form fits at 1300x1000; insufficient 1300x200 uses panel: '+str(height))
            if height==1000:
                h.evaluate(web,"window.kept=document.querySelector('.habit-surface input');window.kept.value='raw short draft';window.kept.dispatchEvent(new Event('input',{bubbles:true}));window.kept.focus();window.kept.setSelectionRange(2,5);window.savedId=window.shortProbe.id;return true;")
                resize(window,420);resize(window,1300)
                check(h.evaluate(web,"return window.kept.isConnected&&window.kept.value==='raw short draft'&&window.shortProbe.id===window.savedId&&document.activeElement===window.kept&&window.kept.selectionStart===2;"),'short popover responsive transition retains same draft/ID/selection')
                h.evaluate(web,"document.querySelector('.surface-actions button').focus();return true;");key('Return')
                check(h.evaluate(web,"return window.shortProbe.expanded&&window.kept.isConnected&&window.shortProbe.id===window.savedId&&window.kept.value==='raw short draft'&&document.activeElement===window.kept;"),'explicit short-form expansion preserves mounted draft/ID and focus')
            window.destroy();h.pump()
        (OUT/'manifest.json').write_text(json.dumps({'evidence':'Synthetic compiled frontend / Ubuntu WebKitGTK — not native Fedora acceptance','checks':checks,'captures':h.manifest},ensure_ascii=False,indent=2)+'\n')
        print(f'PASS {len(checks)} focused assertions; two App screenshots: {OUT}')
    finally:
        os.killpg(server.pid,signal.SIGTERM);server.wait(timeout=10);log.seek(0);print(log.read())
