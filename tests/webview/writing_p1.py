"""WRITE-P1: actual compiled production App, synthetic IPC, existing WebKit/XTest.

Run with xvfb-run -a -s '-screen 0 1500x1100x24 -nolisten tcp'
  /usr/bin/python3 -B tests/webview/writing_p1.py
No prototype imports, native build, graph or host access; unique ignored evidence.
"""
import hashlib
import json
import os
import signal
import subprocess
import tempfile
import time
from uuid import uuid4

import workspace_polish as harness
from workspace_polish import ROOT, Gdk, Gtk, WebKit2, evaluate, pump, wait

OUT=ROOT/'test-artifacts'/('writing-p1-'+time.strftime('%Y%m%d-%H%M%S')+'-'+uuid4().hex[:6])
OUT.mkdir(exist_ok=False)
SERVER=harness.SERVER.replace('5180','5186').replace('__workspace-polish','__writing-p1').replace('workspace_polish.mjs','writing_p1.mjs')
checks=[]
captures=[]

def check(name,code):
    value=evaluate(web,code)
    if value is not True: raise AssertionError(name+': '+str(value))
    checks.append(name)

def js(code): return evaluate(web,code)

def keys(key):
    subprocess.run(['xdotool','key',key],check=True,timeout=5)
    pump(.15)

def ready(expression): return wait(web,expression)

def shot(name):
    pump(.3)
    viewport=js('return [innerWidth,innerHeight];')
    image=Gdk.pixbuf_get_from_window(window.get_window(),0,0,*window.get_size())
    if image is None: raise RuntimeError('No capture: '+name)
    image.savev(str(OUT/(name+'.png')),'png',[],[])
    captures.append({'file':name+'.png','viewport':viewport,'evidence':'Compiled production App/editor + synthetic IPC — Ubuntu WebKitGTK/Xvfb, NOT native Fedora acceptance'})

def appearance(language,theme,calendar='gregorian'):
    js(f'writeP1.appearance({json.dumps(language)},{json.dumps(theme)},{json.dumps(calendar)});return true;')
    pump(.15)

def page(title):
    js(f"[...document.querySelectorAll('.page-list button')].find(b=>b.textContent.includes({json.dumps(title)})).click();return true;")
    ready(f'document.querySelector("#page-heading")?.textContent==={json.dumps(title)}')

def activate(id):
    js(f"const row=document.querySelector('[data-block-id={id}]');const input=row.querySelector('textarea');if(input)input.focus();else row.querySelector('.block-content').click();return true;")
    ready(f'document.querySelector("[data-block-id={id}] textarea")===document.activeElement')

def geometry(label):
    # Compare all neighbor boxes and exact font/wrap metrics at each activation,
    # including empty and final-newline blocks. No prototype input substitution.
    ids=js("return [...document.querySelectorAll('.block-row')].map(el=>el.dataset.blockId);")
    for ident in ids:
        js("document.querySelector('#editor-toolbar').focus();return true;")
        # Escape deactivates via toolbar? Activating another block exchanges the
        # previous textarea; use that resting representation, not a fake clone.
        other=next(i for i in ids if i!=ident)
        if js(f"return !!document.querySelector('[data-block-id={ident}] textarea');"):
            activate(other)
        js("window.before=[...document.querySelectorAll('.block-row')].map(row=>{const el=row.querySelector('.block-content,textarea'),r=el.getBoundingClientRect(),s=getComputedStyle(el);return [row.dataset.blockId,r.x,r.y+document.querySelector('.content').scrollTop,r.width,r.height,s.font,s.lineHeight,s.padding,s.whiteSpace,s.overflowWrap,s.textAlign,s.direction]});return true;")
        activate(ident)
        check(f'{label}: exact rest/edit geometry {ident}',"const after=[...document.querySelectorAll('.block-row')].map(row=>{const el=row.querySelector('.block-content,textarea'),r=el.getBoundingClientRect(),s=getComputedStyle(el);return [row.dataset.blockId,r.x,r.y+document.querySelector('.content').scrollTop,r.width,r.height,s.font,s.lineHeight,s.padding,s.whiteSpace,s.overflowWrap,s.textAlign,s.direction]});return JSON.stringify(before)===JSON.stringify(after)?true:{before,after};")

with tempfile.TemporaryFile(mode='w+') as log:
    server=subprocess.Popen(['node','--input-type=module','-e',SERVER],cwd=ROOT,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
    window=None
    try:
        import urllib.request
        for _ in range(100):
            if server.poll() is not None: raise RuntimeError('Vite exited')
            try:
                with urllib.request.urlopen('http://127.0.0.1:5186/__writing-p1',timeout=1): break
            except OSError: pump(.1)
        else: raise RuntimeError('Loopback fixture startup timeout')
        window=Gtk.Window();window.set_default_size(1300,1000)
        web=WebKit2.WebView.new_with_context(WebKit2.WebContext.new_ephemeral())
        window.add(web);window.show_all();window.move(0,0)
        window.get_window().focus(Gdk.CURRENT_TIME);web.grab_focus()
        web.load_uri('http://127.0.0.1:5186/__writing-p1')
        ready('window.writeP1?.ready')
        js("document.activeElement.blur();document.querySelector('.content').scrollTop=0;return true;")
        shot('01-journal-en-light-rest')
        geometry('English/light Journal')
        activate('j0');js("document.querySelector('.content').scrollTop=0;return true;");shot('02-journal-en-light-editing')
        check('All rows retain compact, accessible task controls at rest and in edit',"return document.querySelectorAll('.task-status.compact').length===8&&[...document.querySelectorAll('.task-status')].every(b=>b.getAttribute('aria-label')&&b.offsetWidth===28);")
        check('Editing has no panel, border or row opacity change',"const row=document.querySelector('.editing'),s=getComputedStyle(row);return s.backgroundColor==='rgba(0, 0, 0, 0)'&&s.borderInlineStartWidth==='0px'&&s.opacity==='1'&&getComputedStyle(row,'::before').width==='2px';")
        js("window.input=document.activeElement;input.setSelectionRange(input.value.length,input.value.length);window.oldText=input.value;return true;")
        subprocess.run(['xdotool','type','--clearmodifiers','--delay','15',' Native typing.'],check=True,timeout=5)
        ready('writeP1.stored()[0].content===oldText+" Native typing."')
        check('Native input and autosave acknowledgement preserve input identity',"return document.activeElement===input&&input.value===oldText+' Native typing.';")
        keys('ctrl+z');ready('writeP1.stored()[0].content===oldText')
        keys('ctrl+shift+z');ready('writeP1.stored()[0].content===oldText+" Native typing."')
        check('Production undo/redo returns acknowledged native text',"return document.querySelector('[data-block-id=j0] textarea').value===oldText+' Native typing.';")
        js("document.activeElement.setSelectionRange(5,10,'backward');return true;")
        # Existing structural Enter, no new editor engine.
        keys('Return');ready('document.querySelector("[data-block-id=split-block] textarea")')
        check('Enter preserves production structural split and focus',"return document.querySelectorAll('.block-row').length===9&&document.activeElement===document.querySelector('[data-block-id=split-block] textarea');")
        keys('ctrl+z');ready('!document.querySelector("[data-block-id=split-block]")')
        activate('j4');js("document.activeElement.setSelectionRange(2,6,'backward');return true;");pump()
        js("document.querySelector('[data-block-id=j4] .task-status').click();return true;")
        ready('document.querySelector(".block-actions-menu:popover-open [data-action=task-status]")')
        js("document.querySelector('.block-actions-menu [data-action=task-status]').click();return true;")
        ready('document.querySelector(".block-task-menu:popover-open [role=menuitemradio]")')
        js("document.querySelector('.block-task-menu [data-action=\"task:done\"]').click();return true;")
        ready('writeP1.stored().find(b=>b.id==="j4").task_status==="done"')
        check('Existing task mutation and exact selection restoration retained',"const el=document.querySelector('[data-block-id=j4] textarea');return el===document.activeElement&&el.selectionStart===2&&el.selectionEnd===6&&el.selectionDirection==='backward';")
        js("document.querySelector('[data-block-id=j1] .disclosure').click();return true;")
        ready('!document.querySelector("[data-block-id=j3]")')
        js("document.querySelector('[data-block-id=j1] .disclosure').click();return true;")
        ready('document.querySelector("[data-block-id=j3]")')
        check('Collapse/expand retains descendants and task status',"return document.querySelector('[data-block-id=j4] .task-status').getAttribute('aria-label').includes('DONE');")
        js("document.querySelector('[data-block-id=j2]').nextElementSibling.querySelector('button').click();return true;")
        ready('document.querySelector("#page-heading").textContent==="Small observations"')
        check('Existing page reference navigation remains usable',"return !!document.querySelector('[data-block-id=t0]');")
        page('Dense writing notes');geometry('Dense Page')
        activate('d0');js("document.querySelector('.content').scrollTop=0;return true;")
        shot('03-dense-page-en-light')
        check('Dense hierarchy has three levels, deeper-only guides and no overflow',"return document.querySelectorAll('.nested').length===15&&document.documentElement.scrollWidth<=innerWidth&&[...document.querySelectorAll('.block-content, .block-row textarea')].every(el=>el.scrollWidth<=el.clientWidth+1);")
        for language,theme in [('en','dark'),('fa','light'),('fa','dark')]:
            appearance(language,theme)
            # A representative root/child/grandchild and task, not all 30 repeats.
            for ident in ['d0','d1','d3','d4']:
                activate(ident)
                check(f'{language}/{theme}: native auto direction and visible text {ident}',f"const el=document.activeElement;return el.dir==='auto'&&getComputedStyle(el).opacity==='1'&&getComputedStyle(el).textAlign==='{'right' if language=='fa' else 'left'}';")
        appearance('fa','dark','gregorian')
        window.resize(420,1000);pump(.3)
        geometry('Narrow Persian/dark Dense Page')
        activate('d3');js("document.querySelector('.content').scrollTop=0;return true;");shot('04-dense-page-fa-dark-narrow')
        check('Narrow RTL indentation is independent of English/Persian content',"const root=document.querySelector('[data-block-id=d0]'),child=document.querySelector('[data-block-id=d1]'),deep=document.querySelector('[data-block-id=d3]');return root.getBoundingClientRect().right>child.getBoundingClientRect().right&&child.getBoundingClientRect().right>deep.getBoundingClientRect().right&&document.activeElement.dir==='auto'&&getComputedStyle(document.activeElement).direction==='rtl';")
        check('Narrow content has no horizontal clipping',"return document.documentElement.scrollWidth<=innerWidth&&[...document.querySelectorAll('.block-content,.block-row textarea')].every(el=>el.scrollWidth<=el.clientWidth+1&&el.scrollHeight<=el.clientHeight+1);")
        activate('d0');check('English content stays LTR under Persian UI',"return document.documentElement.dir==='rtl'&&getComputedStyle(document.activeElement).direction==='ltr';")
        js("window.compose=document.activeElement;window.composeTop=compose.getBoundingClientRect().top+document.querySelector('.content').scrollTop;window.count=writeP1.calls.filter(c=>c.cmd==='editor_apply').length;compose.dispatchEvent(new CompositionEvent('compositionstart',{bubbles:true}));compose.value+=' پیش‌نویس';compose.dispatchEvent(new Event('input',{bubbles:true}));compose.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',isComposing:true,bubbles:true,cancelable:true}));return true;")
        pump(.5)
        check('Synthetic preedit neither splits nor autosaves; input stays mounted',"return document.activeElement===compose&&writeP1.calls.filter(c=>c.cmd==='editor_apply').length===count;")
        check('Narrow pending feedback cannot wrap toolbar and displace writing',"return compose.getBoundingClientRect().top+document.querySelector('.content').scrollTop===composeTop&&getComputedStyle(document.querySelector('#editor-toolbar')).flexWrap==='nowrap';")
        js("compose.dispatchEvent(new CompositionEvent('compositionend',{bubbles:true}));return true;")
        ready('writeP1.stored("A","dense")[0].content.endsWith(" پیش‌نویس")')
        appearance('en','light')
        window.resize(1300,1000);pump(.3)
        page('Small observations');activate('t0')
        js("document.activeElement.value+=' retained on departure';document.activeElement.dispatchEvent(new Event('input',{bubbles:true}));return true;")
        page('Dense writing notes');page('Small observations')
        check('Page departure flushes and restores acknowledged draft exactly',"return document.querySelector('[data-block-id=t0] .block-content').textContent.endsWith(' retained on departure');")
        activate('t0');js("document.activeElement.value+=' across graph';document.activeElement.dispatchEvent(new Event('input',{bubbles:true}));document.querySelector('.graph-switch').click();return true;")
        ready('document.querySelector("#graph-switch-candidate-0")')
        js("document.querySelector('#graph-switch-candidate-0').click();return true;")
        ready('writeP1.stored("A","target")[0].content.endsWith(" across graph")&&document.querySelector(".graph-name").textContent==="B"')
        js("writeP1.seedRecovery();document.querySelector('.graph-switch').click();return true;")
        ready('document.querySelector("#graph-switch-candidate-0")')
        js("document.querySelector('#graph-switch-candidate-0').click();return true;")
        ready('document.querySelector(".graph-name").textContent==="A"&&document.querySelector(".recovery-notice")')
        page('Small observations')
        check('A/B/A graph navigation retains A draft without cross-graph leakage',"return document.querySelector('[data-block-id=t0] .block-content').textContent.endsWith(' across graph')&&writeP1.stored('B','target')[0].content!=='A linked page, not a different editor. retained on departure across graph';")
        js("document.querySelector('.recovery-notice button').click();return true;")
        ready('document.querySelector(".recovery-review").open')
        js("document.querySelector('.recovery-list button').click();return true;")
        ready('document.querySelector(".comparison textarea")')
        check('Real Recovery UI compares retained IPC fixtures without replacing text',"const fields=document.querySelectorAll('.comparison textarea');return fields.length===2&&fields[0].readOnly&&fields[1].value.includes('Older retained')&&writeP1.snapshots.length===1;")
        keys('Escape')
        check('Closing real recovery review retains unresolved notice and snapshot',"return !document.querySelector('.recovery-review').open&&!!document.querySelector('.recovery-notice')&&writeP1.snapshots.length===1;")
        activate('t0')
        js("window.errorInput=document.activeElement;writeP1.hold=true;writeP1.failRecovery=true;errorInput.value+=' failure draft';errorInput.dispatchEvent(new Event('input',{bubbles:true}));return true;")
        ready('document.querySelector(".header-status").textContent.includes("Saving")')
        check('Pending edits remain explicitly visible',"return document.querySelector('.header-status').classList.contains('pending')&&document.querySelector('.header-status').getAttribute('role')==='status'&&/Pending|Saving/.test(document.querySelector('.header-status').textContent);")
        js("writeP1.hold=false;writeP1.fail=true;writeP1.reject();return true;")
        ready('document.querySelector(".header-status.problem")&&document.querySelector(".editor-problems .save-problem [role=alert]")')
        ready('document.querySelector(".page-document").textContent.includes("Retry recovery snapshot")')
        check('Failed save and recovery failure retain input, warnings and explicit retry',"return document.activeElement===errorInput&&errorInput.value.endsWith(' failure draft')&&document.querySelectorAll('.page-document [role=alert]').length>=2;")
        shot('05-save-and-recovery-error')
        js("writeP1.fail=false;writeP1.failRecovery=false;[...document.querySelectorAll('.page-document button')].find(b=>b.textContent==='Retry saves / clear error').click();return true;")
        ready('writeP1.stored("A","target")[0].content.endsWith(" failure draft")&&!document.querySelector(".header-status.problem")')
        check('Explicit retry acknowledges retained text through the existing controller',"return document.querySelector('[data-block-id=t0] textarea')===errorInput;")
        check('No fixture runtime errors',"return writeP1.error===null?true:writeP1.error;")
        files=['src/App.svelte','src/lib/textDirection.ts','src/lib/editor/BlockRow.svelte','src/lib/editor/PageEditor.svelte','src/lib/editor/TaskStatus.svelte','tests/webview/writing_p1.mjs','tests/webview/writing_p1.py']
        (OUT/'manifest.json').write_text(json.dumps({'evidence':'Production Svelte + synthetic IPC, not native Fedora acceptance','checks':checks,'captures':captures,'source_sha256':{p:hashlib.sha256((ROOT/p).read_bytes()).hexdigest() for p in files}},ensure_ascii=False,indent=2)+'\n')
        print(f'{len(checks)} focused production-frontend checks PASS. Evidence: {OUT}')
    finally:
        if window is not None:window.destroy();pump()
        if server.poll() is None:os.killpg(server.pid,signal.SIGTERM)
        server.wait(timeout=10)
        log.seek(0)
        text=log.read()
        if text: print(text[-5000:])
