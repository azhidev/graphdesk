"""Bounded Batch A follow-up. Synthetic compiled frontend / Ubuntu WebKitGTK.

Run with the same xvfb-run command as workspace_polish.py. Uses XTest through
existing xdotool for wheel, Tab, Shift+Tab, Return and pointer input; never
scrollIntoView or synthetic DOM clicks as reachability evidence. Optional
--habits-only bounds a rerun to the narrow dialog.
"""
import json
import os
import signal
import subprocess
import sys
import tempfile
import time
import urllib.request

import workspace_polish as harness
from workspace_polish import Gdk, Gtk, WebKit2, action, evaluate, pump, wait

OUT = harness.ROOT / 'test-artifacts' / ('batch-a-reachability-' + time.strftime('%Y%m%d-%H%M%S'))
OUT.mkdir(exist_ok=False)
harness.OUT = OUT
checks = []


def check(value, label, detail=None):
    if not value:
        raise AssertionError(label + ': ' + str(detail))
    checks.append({'check': label, 'detail': detail})


def input_event(*args):
    subprocess.run(['xdotool', *map(str, args)], check=True, timeout=5)
    pump(.15)


def state(web, selector):
    return evaluate(web, """
      const d=document.querySelector('dialog[open]'), el=document.querySelector(%s);
      if(!d||!el) return null;
      const r=el.getBoundingClientRect(), dr=d.getBoundingClientRect();
      // Stay inside rounded painted corners rather than testing transparent pixels.
      const points=[[r.left+8,r.top+8],[r.right-8,r.top+8],
                    [r.left+8,r.bottom-8],[r.right-8,r.bottom-8],
                    [(r.left+r.right)/2,(r.top+r.bottom)/2]];
      return {text:el.textContent.trim(), disabled:el.disabled, focused:document.activeElement===el,
        visible:r.top>=Math.max(0,dr.top+d.clientTop)&&r.bottom<=Math.min(innerHeight,dr.top+d.clientTop+d.clientHeight)
          &&points.every(([x,y])=>{const hit=document.elementFromPoint(x,y);return hit===el||el.contains(hit);}),
        x:(r.left+r.right)/2,y:(r.top+r.bottom)/2,scroll:d.scrollTop,max:d.scrollHeight-d.clientHeight,
        rect:{top:r.top,bottom:r.bottom,left:r.left,right:r.right},
        dialog:{top:dr.top,bottom:dr.bottom,clientHeight:d.clientHeight,clientTop:d.clientTop},
        hits:points.map(([x,y])=>document.elementFromPoint(x,y)?.outerHTML.slice(0,160)),
        active:document.activeElement?.outerHTML.slice(0,180)};
    """ % json.dumps(selector))


def wheel(web, direction, count=30):
    point = evaluate(web, "const r=document.querySelector('dialog[open]').getBoundingClientRect();return {x:r.left+r.width/2,y:r.top+r.height/2};")
    input_event('mousemove', round(point['x']), round(point['y']))
    input_event('click', '--repeat', count, '--delay', 20, direction)
    pump(.3)


def tab_to(web, selector, key='Tab', limit=40):
    for n in range(limit):
        input_event('key', key)
        current = state(web, selector)
        if current['focused']:
            check(current['visible'] and not current['disabled'], selector + ' reached by ' + key, current)
            return
    raise AssertionError('Keyboard did not reach ' + selector)


def pointer_click(web, selector):
    current = state(web, selector)
    check(current['visible'] and not current['disabled'], selector + ' pointer hit-test', current)
    input_event('mousemove', round(current['x']), round(current['y']))
    input_event('click', 1)


with tempfile.TemporaryFile(mode='w+') as log:
    server = subprocess.Popen(['node','--input-type=module','-e',harness.SERVER],cwd=harness.ROOT,
                              stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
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
        for habits in ((True,) if '--habits-only' in sys.argv else (False, True)):
            window = Gtk.Window()
            window.set_default_size(420 if habits else 1300,1000)
            web = WebKit2.WebView.new_with_context(WebKit2.WebContext.new_ephemeral())
            window.add(web); window.show_all(); window.move(0,0)
            window.get_window().focus(Gdk.CURRENT_TIME); web.grab_focus()
            web.load_uri(url + ('?lang=fa&theme=dark' if habits else '?lang=en&theme=light'))
            wait(web, 'window.polish?.ready')
            if habits:
                action(web,'habits'); action(web,'form')
                # Native entry into the initially focused Name. Timestamp defaults
                # already resolve through synthetic IPC; no change to validation.
                input_event('type','--clearmodifiers','Synthetic reachability habit')
                selector = 'dialog[open] form > button.primary'
                wait(web, "!document.querySelector('dialog[open] form > button.primary').disabled")
                check(evaluate(web,"return document.querySelector('dialog[open] form').checkValidity();"), 'synthetic positive habit is valid')
            else:
                action(web,'settings')
                selector = '.settings-done'
            initial = state(web, selector)
            check(not initial['visible'], selector + ' initially partially/fully outside scrollport', initial)
            wheel(web, 5)
            bottom = state(web, selector)
            if not bottom['visible']:
                harness.capture(window,web,'diagnostic-wheel-bottom')
            check(bottom['visible'] and abs(bottom['scroll']-bottom['max'])<=1,
                  selector + ' wheel reaches final content and unobscured action', bottom)
            # Go back up by real wheel input; Tab must independently reveal action.
            wheel(web, 4)
            check(not state(web,selector)['visible'], selector + ' wheel returned to top')
            tab_to(web,selector)
            if habits:
                # Observe trusted activation on the actual visible Save control.
                # Cancel the submit in the fixture only: no mutation is attempted.
                evaluate(web,"""window.reach={clicks:0,submits:0};
                  document.querySelector('dialog[open] form > button.primary').addEventListener('click',e=>{if(e.isTrusted)window.reach.clicks++});
                  document.querySelector('dialog[open] form').addEventListener('submit',e=>{e.preventDefault();e.stopImmediatePropagation();window.reach.submits++},true);
                  return true;""")
                input_event('key','Return')
                pointer_click(web,selector)
                check(evaluate(web,'return window.reach.clicks===2&&window.reach.submits===2;'), 'visible enabled Save receives keyboard and pointer activation; fixture blocks submit')
                tab_to(web,'.dialog-header button')
                input_event('key','Return')
                wait(web,"document.querySelector('.discard-guard')")
                check(evaluate(web,"return document.activeElement===document.querySelector('.discard-guard button');"), 'keyboard Cancel reaches existing discard guard')
                pointer_click(web,'.discard-guard button')
                tab_to(web,selector)
                wheel(web,5)
                harness.capture(window,web,'02-habits-fa-dark-bottom-420x1000')
                # Cancel is intentionally at the top, not a second bottom footer.
                tab_to(web,'.dialog-header button',key='shift+Tab')
                harness.capture(window,web,'03-habits-fa-dark-cancel-420x1000')
            else:
                wheel(web,5)
                harness.capture(window,web,'01-settings-bottom-1300x1000')
                input_event('key','Return')
                check(evaluate(web,"return !document.querySelector('.settings-dialog').open;"), 'visible Done receives keyboard activation and closes Settings')
                action(web,'settings'); wheel(web,5)
                pointer_click(web,selector)
                check(evaluate(web,"return !document.querySelector('.settings-dialog').open;"), 'visible Done receives pointer activation and closes Settings')
            window.destroy(); pump()
        (OUT/'manifest.json').write_text(json.dumps({'evidence':'Synthetic compiled-frontend / Ubuntu WebKitGTK — not native Fedora acceptance',
            'checks':checks,'captures':harness.manifest},ensure_ascii=False,indent=2)+'\n')
        print(f'PASS: {len(checks)} focused reachability assertions. Evidence: {OUT}')
    finally:
        os.killpg(server.pid,signal.SIGTERM); server.wait(timeout=10)
        log.seek(0); print(log.read())
