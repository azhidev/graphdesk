"""Focused correction probe. Real App/editor + synthetic IPC, not native Fedora.

Use --diagnose to record pre-fix metrics without asserting a pass. Every run
reserves new ignored artifacts; existing workspace harness is loopback/no-watch.
"""
import hashlib
import json
import os
import signal
import subprocess
import sys
import tempfile
import time
from uuid import uuid4

import workspace_polish as harness
from workspace_polish import ROOT, Gdk, Gtk, WebKit2, evaluate, pump, wait

OUT=ROOT/'test-artifacts'/('writing-p1-corrections-'+time.strftime('%Y%m%d-%H%M%S')+'-'+uuid4().hex[:6])
OUT.mkdir(exist_ok=False)
SERVER=harness.SERVER.replace('5180','5187').replace('__workspace-polish','__writing-corrections').replace('workspace_polish.mjs','writing_p1.mjs')
checks=[]
captures=[]
def js(code):return evaluate(web,code)
def ready(expression):return wait(web,expression)
def check(name,code):
    value=js(code)
    if value is not True:raise AssertionError(name+': '+str(value))
    checks.append(name)
def keys(key):
    subprocess.run(['xdotool','key',key],check=True,timeout=5);pump(.12)
def shot(name):
    pump(.25)
    viewport=js('return [innerWidth,innerHeight];')
    image=Gdk.pixbuf_get_from_window(window.get_window(),0,0,*window.get_size())
    if image is None:raise RuntimeError('Capture failed: '+name)
    image.savev(str(OUT/(name+'.png')),'png',[],[])
    captures.append({'file':name+'.png','viewport':viewport})

with tempfile.TemporaryFile(mode='w+') as log:
    server=subprocess.Popen(['node','--input-type=module','-e',SERVER],cwd=ROOT,stdout=log,stderr=subprocess.STDOUT,start_new_session=True)
    window=None
    try:
        import urllib.request
        for _ in range(100):
            if server.poll() is not None:raise RuntimeError('Vite exited')
            try:
                with urllib.request.urlopen('http://127.0.0.1:5187/__writing-corrections',timeout=1):break
            except OSError:pump(.1)
        else:raise RuntimeError('Fixture startup timeout')
        window=Gtk.Window();window.set_default_size(1300,1000)
        web=WebKit2.WebView.new_with_context(WebKit2.WebContext.new_ephemeral())
        window.add(web);window.show_all();window.move(0,0)
        window.get_window().focus(Gdk.CURRENT_TIME);web.grab_focus()
        web.load_uri('http://127.0.0.1:5187/__writing-corrections')
        ready('window.writeP1?.ready')
        if '--diagnose' not in sys.argv:
            js("import('/tests/webview/text_direction.mjs').then(m=>{window.directionChecks={checks:m.run()};}).catch(e=>window.directionChecks={error:String(e)});return true;")
            result=ready('window.directionChecks')
            if 'error' in result:raise AssertionError(result['error'])
            checks.extend(result['checks'])
        js("window.arrow=document.querySelector('[data-block-id=j1] .disclosure');window.arrowMetrics=()=>{const r=arrow.getBoundingClientRect(),s=getComputedStyle(arrow);return {box:[r.x,r.y+document.querySelector('.content').scrollTop,r.width,r.height],opacity:s.opacity,background:s.backgroundColor,transform:s.transform,disabled:arrow.disabled,guarded:arrow.getAttribute('aria-disabled'),expanded:arrow.getAttribute('aria-expanded'),same:document.querySelector('[data-block-id=j1] .disclosure')===arrow};};window.beforeArrow=arrowMetrics();document.querySelector('[data-block-id=j0] .block-content').click();return true;")
        ready('document.querySelector("[data-block-id=j0] textarea")===document.activeElement')
        js("window.arrowFrames=[];window.sampleArrows=true;window.trackArrow=()=>{arrowFrames.push(arrowMetrics());if(sampleArrows)requestAnimationFrame(trackArrow);};trackArrow();writeP1.hold=true;return true;")
        subprocess.run(['xdotool','type','--clearmodifiers','--delay','25',' pending'],check=True,timeout=5)
        if '--diagnose' not in sys.argv:
            check('Native typing retains the arrow before save acknowledgement',"const a=arrowMetrics();return a.same&&JSON.stringify(a.box)===JSON.stringify(beforeArrow.box)&&a.opacity===beforeArrow.opacity&&a.expanded==='true';")
        ready('writeP1.pending')
        js("window.savingArrow=arrowMetrics();arrow.click();return true;")
        ready('document.querySelector(".outline").getAttribute("aria-busy")==="true"')
        diagnosis=js("const p=document.querySelector('[data-block-id=j3] .block-content'),e=document.querySelector('[data-block-id=j0] textarea');return {idle:beforeArrow,saving:savingArrow,locked:arrowMetrics(),alignment:{persian:getComputedStyle(p).textAlign,persianDirection:getComputedStyle(p).direction,english:getComputedStyle(e).textAlign,englishDirection:getComputedStyle(e).direction},guides:[...document.querySelectorAll('.nested')].map(r=>r.dataset.blockId)};")
        (OUT/'diagnosis.json').write_text(json.dumps(diagnosis,ensure_ascii=False,indent=2)+'\n')
        if '--diagnose' in sys.argv:
            print(json.dumps(diagnosis,ensure_ascii=False,indent=2))
            print('Diagnostic evidence only, not acceptance:',OUT)
        else:
            check('Collapse arrow retains DOM, box, opacity and paint while save/flush is locked',"const a=arrowMetrics();return a.same&&JSON.stringify(a.box)===JSON.stringify(beforeArrow.box)&&a.opacity===beforeArrow.opacity&&a.background===beforeArrow.background&&a.transform===beforeArrow.transform&&!a.disabled&&a.guarded==='true';")
            js("window.editCalls=()=>writeP1.calls.filter(c=>c.cmd==='editor_apply'||c.cmd==='editor_history').length;window.lockedCalls=editCalls();window.blockedClick=arrow.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true}));arrow.focus();return true;")
            keys('Return');keys('space')
            check('Pending pointer and native keyboard activation are blocked without hiding or defocusing arrow',"const state={cancelled:!blockedClick,focused:document.activeElement===arrow,expanded:arrow.getAttribute('aria-expanded'),calls:editCalls(),lockedCalls,label:arrow.getAttribute('aria-label')};return state.cancelled&&state.focused&&state.expanded==='true'&&state.calls===state.lockedCalls&&state.label.length>0?true:state;")
            js('window.sampleArrows=false;return true;')
            check('Every sampled frame has identical arrow DOM, scrollport box, opacity and paint',"return arrowFrames.length>5&&arrowFrames.every(a=>a.same&&JSON.stringify(a.box)===JSON.stringify(beforeArrow.box)&&a.opacity===beforeArrow.opacity&&a.background===beforeArrow.background&&a.transform===beforeArrow.transform&&a.expanded===beforeArrow.expanded&&!a.disabled);")
        js('writeP1.hold=false;writeP1.release();return true;')
        ready('!document.querySelector("[data-block-id=j3]")')
        if '--diagnose' not in sys.argv:
            check('Acknowledgement changes only intentional collapse state, not arrow identity/geometry/opacity',"const a=arrowMetrics();return a.same&&JSON.stringify(a.box)===JSON.stringify(beforeArrow.box)&&a.opacity===beforeArrow.opacity&&a.expanded==='false'&&arrow.textContent==='▸'&&!a.disabled&&a.guarded===null;")
            keys('Return')
        else:js('arrow.click();return true;')
        ready('document.querySelector("[data-block-id=j3]")')
        if '--diagnose' not in sys.argv:
            check('Collapse/expand retains arrow and releases only its transient guard',"const a=arrowMetrics();return a.same&&a.opacity===beforeArrow.opacity&&a.guarded===null&&a.expanded==='true';")
            check('Acknowledgement preserves arrow box, paint and accessible expansion state',"const a=arrowMetrics();return JSON.stringify(a.box)===JSON.stringify(beforeArrow.box)&&a.background===beforeArrow.background&&a.transform===beforeArrow.transform&&arrow.textContent==='▾';")
            js("document.querySelector('[data-block-id=j4] .block-content').click();return true;")
            ready('document.querySelector("[data-block-id=j4] textarea")===document.activeElement')
            keys('Tab')
            ready('writeP1.stored().find(b=>b.id==="j4").parent_id==="j2"')
            check('Native Tab preserves nesting and adds only the now-meaningful deeper guide',"const row=document.querySelector('[data-block-id=j4]');return row.classList.contains('nested')&&row.style.getPropertyValue('--depth')==='2'&&document.activeElement===row.querySelector('textarea');")
            keys('shift+Tab')
            ready('writeP1.stored().find(b=>b.id==="j4").parent_id==="j1"')
            check('Native Shift+Tab restores first-level depth without a persistent guide',"const row=document.querySelector('[data-block-id=j4]');return !row.classList.contains('nested')&&row.style.getPropertyValue('--depth')==='1'&&getComputedStyle(row).gridTemplateColumns.startsWith('24px 28px ');")
            js("document.querySelector('[data-block-id=j0] .block-content').click();return true;")
            ready('document.querySelector("[data-block-id=j0] textarea")===document.activeElement')
            for language,theme,width in [('en','light',1300),('fa','dark',1300),('fa','dark',420)]:
                js(f'writeP1.appearance({json.dumps(language)},{json.dumps(theme)});return true;')
                window.resize(width,1000);pump(.3)
                edge='left' if language=='en' else 'right'
                check(f'{language}/{width}: every block follows outline alignment, not content direction',f"return [...document.querySelectorAll('.block-content,.block-row textarea')].every(el=>el.dir==='auto'&&getComputedStyle(el).textAlign==='{edge}');")
                check(f'{language}/{width}: Persian and English retain independent natural directions',"const p=document.querySelector('[data-block-id=j3] .block-content'),e=document.querySelector('[data-block-id=j0] textarea');return getComputedStyle(p).direction==='rtl'&&getComputedStyle(e).direction==='ltr';")
                check(f'{language}/{width}: only deeper hierarchy has guides; indent and fixed gutters unchanged',"return [...document.querySelectorAll('.block-row')].every(row=>{const depth=Number(row.style.getPropertyValue('--depth')),s=getComputedStyle(row),guide=getComputedStyle(row,'::after');return row.classList.contains('nested')===(depth>1)&&(depth>1?guide.width==='1px'&&guide.content==='\"\"':guide.content==='none')&&s.gridTemplateColumns.startsWith('24px 28px ')&&s.marginBlockStart==='3px';});")
                # Compare real rest/edit representations and all neighboring boxes.
                js("document.querySelector('[data-block-id=j0] textarea').focus();window.boxes=()=>[...document.querySelectorAll('.block-row')].map(row=>{const el=row.querySelector('.block-content,textarea'),r=el.getBoundingClientRect(),s=getComputedStyle(el);return [row.dataset.blockId,r.x,r.y+document.querySelector('.content').scrollTop,r.width,r.height,s.font,s.lineHeight,s.textAlign,s.direction]});window.restBoxes=boxes();document.querySelector('[data-block-id=j3] .block-content').click();return true;")
                ready('document.querySelector("[data-block-id=j3] textarea")===document.activeElement')
                check(f'{language}/{width}: exact Persian rest/edit geometry and shared physical alignment',"return JSON.stringify(boxes())===JSON.stringify(restBoxes);")
                js("window.nativeInput=document.activeElement;window.exactText=nativeInput.value;nativeInput.setSelectionRange(2,8,'backward');return true;")
                keys('Left')
                check(f'{language}/{width}: native mixed-script selection/caret movement never rewrites text',"return document.activeElement===nativeInput&&nativeInput.value===exactText&&nativeInput.selectionStart===nativeInput.selectionEnd&&getComputedStyle(nativeInput).direction==='rtl';")
                check(f'{language}/{width}: no horizontal clipping or overflow',"return document.documentElement.scrollWidth<=innerWidth&&[...document.querySelectorAll('.block-content,.block-row textarea')].every(el=>el.scrollWidth<=el.clientWidth+1&&el.scrollHeight<=el.clientHeight+1);")
                js("document.querySelector('.content').scrollTop=0;return true;")
                shot(f'{language}-{width}-mixed-outline-editing')
                js("document.querySelector('[data-block-id=j0] .block-content').click();return true;")
                ready('document.querySelector("[data-block-id=j0] textarea")===document.activeElement')
            check('No fixture runtime errors',"return writeP1.error===null?true:writeP1.error;")
            files=['src/lib/textDirection.ts','src/lib/editor/BlockRow.svelte','src/lib/editor/PageEditor.svelte','tests/webview/text_direction.mjs','tests/webview/writing_p1_corrections.py','tests/webview/writing_p1.mjs']
            (OUT/'manifest.json').write_text(json.dumps({'evidence':'Production Svelte + synthetic IPC, Ubuntu WebKitGTK/Xvfb, not native Fedora acceptance','checks':checks,'captures':captures,'arrow_frames':js('return arrowFrames;'),'source_sha256':{p:hashlib.sha256((ROOT/p).read_bytes()).hexdigest() for p in files}},ensure_ascii=False,indent=2)+'\n')
            print('Evidence:',OUT)
        print(f'{len(checks)} correction checks PASS.' if '--diagnose' not in sys.argv else 'Pre-fix diagnostic complete.')
    finally:
        if window is not None:window.destroy();pump()
        if server.poll() is None:os.killpg(server.pid,signal.SIGTERM)
        server.wait(timeout=10)
        log.seek(0);text=log.read()
        if text:print(text[-3000:])
