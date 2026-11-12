"""Isolated no-Refresh initial-load diagnosis. No production file is instrumented
on disk: this Vite-only pre-transform records lock/mount/enable/load transitions.
Run using the existing xvfb-run setup. Not initial-load acceptance or Fedora.
"""
import json
import os
import signal
import subprocess
import tempfile
import time
import urllib.request
import workspace_polish as h

PROBE = r"""{name:'initial-scan-trace',enforce:'pre',transform(code,id){
  const replace=(from,to)=>{if(!code.includes(from))throw Error('Probe target changed: '+from);code=code.replace(from,to);};
  if(id.endsWith('/src/App.svelte')) {
    replace('busy = true; operation = label;', "busy = true; globalThis.__scanProbe?.('app.lock',{locked,busy,view}); operation = label;");
    replace("finally { busy = false; operation = '';", "finally { busy = false; globalThis.__scanProbe?.('app.unlock',{locked,busy,view}); operation = '';");
    replace("view = 'extension';", "view = 'extension'; globalThis.__scanProbe?.('app.destination',{locked,busy,view});");
  } else if(id.endsWith('/src/lib/habits/HabitsView.svelte')) {
    replace('if (!disabled) void model.load();', "globalThis.__scanProbe?.('view.mount',{disabled}); if (!disabled) void model.load();");
    replace('const enabled = !disabled; untrack', "const enabled = !disabled; globalThis.__scanProbe?.('view.disabled',{disabled}); untrack");
    replace('const timer = setInterval', "globalThis.__scanProbe?.('view.timer-installed',{delayMs:60000}); const timer = setInterval");
  } else if(id.endsWith('/src/lib/habits/controller.ts')) {
    replace('setEnabled(enabled: boolean) {', "setEnabled(enabled: boolean) { globalThis.__scanProbe?.('controller.enabled',{enabled,loaded:this.loaded});");
    replace('async load(append = false) {', "async load(append = false) { globalThis.__scanProbe?.('controller.load',{append,enabled:this.enabled,loaded:this.loaded});");
  } else return;
  return {code,map:null};
}},"""

with tempfile.TemporaryFile(mode='w+') as log:
    script = h.SERVER.replace('/tests/webview/workspace_polish.mjs', '/tests/webview/habits.mjs').replace('plugins:[', 'plugins:[' + PROBE)
    server = subprocess.Popen(['node','--input-type=module','-e',script],cwd=h.ROOT,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
    try:
        url = 'http://127.0.0.1:5180/__workspace-polish?initialScan=1'
        for _ in range(100):
            if server.poll() is not None: raise RuntimeError('Vite exited')
            try:
                with urllib.request.urlopen(url,timeout=1): break
            except OSError: time.sleep(.1)
        else: raise RuntimeError('Vite startup timeout')
        window=h.Gtk.Window(); window.set_default_size(1300,1000)
        web=h.WebKit2.WebView.new_with_context(h.WebKit2.WebContext.new_ephemeral())
        window.add(web); window.show_all(); web.load_uri(url)
        outcome=h.wait(web,'window.__result')
        print(json.dumps(outcome,indent=2))
        if not outcome.get('ok'): raise RuntimeError('Initial-scan diagnostic failed')
        out=h.ROOT/'test-artifacts'/('habits-initial-scan-'+time.strftime('%Y%m%d-%H%M%S'))
        out.mkdir(exist_ok=False)
        outcome['evidence']='Synthetic compiled frontend / Ubuntu WebKitGTK — not native Fedora acceptance'
        (out/'trace.json').write_text(json.dumps(outcome,indent=2)+'\n')
        print('Diagnostic trace:',out/'trace.json')
        window.destroy()
    finally:
        os.killpg(server.pid,signal.SIGTERM); server.wait(timeout=10)
        log.seek(0); print(log.read())
