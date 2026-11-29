"""Standalone synthetic prototype, Ubuntu WebKitGTK/Xvfb; no app or graphs.

Uses existing GTK/WebKit and xdotool. Each run reserves a new evidence directory.
No server, installs, network, builds, production imports or storage APIs.
"""
import hashlib
import json
import shutil
import subprocess
import time
from pathlib import Path
from uuid import uuid4

import gi
gi.require_version('Gtk', '3.0')
gi.require_version('Gdk', '3.0')
gi.require_version('WebKit2', '4.1')
from gi.repository import Gdk, Gtk, WebKit2

ROOT = Path(__file__).resolve().parent
if shutil.disk_usage(ROOT).free < 256 * 1024 * 1024:
    raise RuntimeError('Below 256 MiB guest free space; no rendering or cleanup.')
OUT = ROOT / 'screenshots' / ('review-' + time.strftime('%Y%m%d-%H%M%S') + '-' + uuid4().hex[:6])
OUT.mkdir(parents=True, exist_ok=False)
checks, screenshots = [], []


def pump(seconds=.15):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        while Gtk.events_pending():
            Gtk.main_iteration_do(False)
        time.sleep(.01)


def evaluate(code):
    result = {}
    def finished(view, task):
        try:
            result['value'] = json.loads(view.run_javascript_finish(task).get_js_value().to_string())
        except Exception as exc:
            result['error'] = str(exc)
    web.run_javascript('JSON.stringify((()=>{' + code + '})())', None, finished)
    end = time.monotonic() + 8
    while not result and time.monotonic() < end:
        pump(.02)
    if 'value' not in result:
        raise RuntimeError(result.get('error', 'JS timeout'))
    return result['value']


def check(name, code):
    value = evaluate(code)
    if value is not True:
        raise AssertionError(f'{name}: {value!r}')
    checks.append(name)
    print('PASS:', name)


def keys(*args):
    subprocess.run(['xdotool', *args], check=True, timeout=8)
    pump()


def click(selector):
    point = evaluate(f"const r=document.querySelector({json.dumps(selector)}).getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2];")
    keys('mousemove', str(round(point[0])), str(round(point[1])))
    keys('click', '1')


def shot(name):
    pump(.25)
    viewport = evaluate('return [innerWidth, innerHeight];')
    pixbuf = Gdk.pixbuf_get_from_window(window.get_window(), 0, 0, *window.get_size())
    if pixbuf is None:
        raise RuntimeError('No capture: ' + name)
    pixbuf.savev(str(OUT / (name + '.png')), 'png', [], [])
    screenshots.append({'file': name + '.png', 'viewport': viewport,
                        'label': 'Standalone synthetic HTML prototype — Ubuntu WebKitGTK/Xvfb, NOT production/native Fedora acceptance'})
    print('CAPTURE:', name, viewport)


def control(selector, value):
    evaluate(f"const el=document.querySelector({json.dumps(selector)});el.value={json.dumps(value)};el.dispatchEvent(new Event('change',{{bubbles:true}}));return true;")
    pump()


def wait_for(code):
    deadline = time.monotonic() + 8
    while time.monotonic() < deadline:
        if evaluate(code) is True:
            return
        pump(.02)
    raise AssertionError('Timed out waiting for browser input settlement: ' + code)


window = Gtk.Window()
window.set_default_size(1300, 900)
web = WebKit2.WebView.new_with_context(WebKit2.WebContext.new_ephemeral())
manager = web.get_user_content_manager()
manager.add_script(WebKit2.UserScript.new(
    'window.fixtureErrors=[];addEventListener("error",e=>fixtureErrors.push(e.message));'
    'addEventListener("unhandledrejection",e=>fixtureErrors.push(String(e.reason)));'
    'addEventListener("securitypolicyviolation",e=>fixtureErrors.push("CSP: "+e.violatedDirective));',
    WebKit2.UserContentInjectedFrames.TOP_FRAME, WebKit2.UserScriptInjectionTime.START, None, None))
window.add(web)
done = []
web.connect('load-changed', lambda _, event: done.append(True) if event == WebKit2.LoadEvent.FINISHED else None)
window.show_all()
window.move(0, 0)
web.load_uri((ROOT / 'index.html').as_uri())
try:
    deadline = time.monotonic() + 12
    while not done and time.monotonic() < deadline:
        pump(.02)
    if not done:
        raise RuntimeError('Load timeout')
    window.get_window().focus(Gdk.CURRENT_TIME)
    web.grab_focus()
    pump(.3)
    check('Default English/LTR, Gregorian and light; writing above fold', "return document.documentElement.lang==='en'&&document.documentElement.dir==='ltr'&&document.documentElement.dataset.theme==='light'&&document.querySelector('#calendar').value==='gregory'&&document.querySelector('.writing').getBoundingClientRect().top<220;")
    check('Three outline levels, task and mixed text', "return [0,1,2].every(d=>document.querySelector(`[data-depth='${d}']`))&&document.querySelectorAll('.task-marker input').length===1&&document.querySelectorAll('.writing').length===8&&document.querySelectorAll('.writing')[3].value.includes('یک فکر');")
    evaluate("window.originalInputs=[...document.querySelectorAll('.writing')];window.geometry=originalInputs.map(el=>{const r=el.getBoundingClientRect(),s=getComputedStyle(el);return [r.x,r.y,r.width,r.height,s.fontSize,s.lineHeight,s.padding,s.textAlign,el.scrollHeight]});return true;")
    shot('01-desktop-en-light-rest')
    evaluate("document.querySelector('.writing').focus();document.querySelector('.writing').setSelectionRange(18,18);return true;")
    check('Rest/edit text geometry and line wrapping unchanged for every paragraph', "return originalInputs.every((el,i)=>{const r=el.getBoundingClientRect(),s=getComputedStyle(el);return JSON.stringify([r.x,r.y,r.width,r.height,s.fontSize,s.lineHeight,s.padding,s.textAlign,el.scrollHeight])===JSON.stringify(geometry[i]);});")
    check('Focus is a small margin mark, no panel or input background', "const el=document.activeElement,row=el.closest('.row');return el.className==='writing'&&getComputedStyle(el).backgroundColor==='rgba(0, 0, 0, 0)'&&getComputedStyle(row).backgroundColor==='rgba(0, 0, 0, 0)'&&getComputedStyle(row,'::before').width==='2px'&&!document.querySelector('dialog[open]');")
    shot('02-desktop-en-light-editing')
    keys('type', '--clearmodifiers', '--delay', '20', 'quiet ')
    check('XTest native typing retains input node and insertion location', "return document.activeElement===originalInputs[0]&&originalInputs[0].value.slice(18,24)==='quiet ';")
    keys('key', 'Return')
    check('Native Enter inserts newline, does not claim structural split', "return document.activeElement===originalInputs[0]&&originalInputs[0].value.includes('quiet \\n')&&document.querySelectorAll('.writing').length===8;")
    keys('key', 'ctrl+z')
    check('Native undo remains available', "return !originalInputs[0].value.includes('quiet \\n');")
    keys('key', 'ctrl+shift+z')
    check('Native redo restores the multiline draft', "return originalInputs[0].value.includes('quiet \\n');")
    keys('key', 'ctrl+z')
    evaluate("window.draft=originalInputs[0].value;originalInputs[0].setSelectionRange(7,14,'backward');return true;")
    keys('key', 'ctrl+period')
    check('Ctrl+. opens compact nonmodal context menu; native input untouched', "return document.querySelector('#actions').matches(':popover-open')&&document.activeElement.id==='task-action'&&originalInputs[0].value===draft&&!document.querySelector('dialog[open]');")
    check('Desktop menu is compact, anchored at block margin and clear of text', "const a=document.querySelector('#actions').getBoundingClientRect(),b=originalInputs[0].closest('.row').querySelector('.marker').getBoundingClientRect();return a.right<=b.left&&Math.abs(a.top-b.top)<1&&a.height<=110&&a.width===220;")
    check('Menu opening cannot reflow underlying writing', "return originalInputs.every((el,i)=>el.getBoundingClientRect().width===geometry[i][2])&&originalInputs[1].getBoundingClientRect().y===geometry[1][1];")
    shot('04-context-actions')
    keys('key', 'End')
    check('Menu End reaches dismissal', "return document.activeElement.id==='menu-dismiss';")
    keys('key', 'Down')
    check('Menu arrows wrap to first enabled action', "return document.activeElement.id==='task-action';")
    keys('key', 'Home')
    keys('key', 'Escape')
    check('Escape restores exact native selection after contextual disclosure', "return !document.querySelector('dialog[open]')&&document.activeElement===originalInputs[0]&&originalInputs[0].selectionStart===7&&originalInputs[0].selectionEnd===14&&originalInputs[0].selectionDirection==='backward';")
    click('.marker')
    check('Pointer margin disclosure preserves backward native selection', "return document.querySelector('#actions').matches(':popover-open')&&originalInputs[0].selectionStart===7&&originalInputs[0].selectionEnd===14;")
    keys('key', 'Escape')
    check('Pointer-opened menu restores text focus and exact selection', "return document.activeElement===originalInputs[0]&&originalInputs[0].selectionStart===7&&originalInputs[0].selectionEnd===14&&originalInputs[0].selectionDirection==='backward';")
    keys('key', 'ctrl+period')
    keys('key', 'Tab')
    check('Tab exits nonmodal menu without a focus trap', "return !document.querySelector('#actions').matches(':popover-open')&&!document.activeElement.closest('#actions');")
    evaluate("originalInputs[0].focus();originalInputs[0].setSelectionRange(7,14,'backward');return true;")
    keys('key', 'ctrl+backslash')
    check('Keyboard navigation disclosure has native modal focus and orientation', "return document.querySelector('#navigation').open&&document.querySelector('#nav-toggle').getAttribute('aria-expanded')==='true'&&document.activeElement.getAttribute('aria-current')==='page';")
    shot('05-navigation')
    keys('key', 'Tab')
    check('Tab stays in modal navigation', "return document.activeElement.closest('dialog')?.id==='navigation';")
    keys('key', 'Escape')
    check('Navigation Escape restores writing selection', "return document.activeElement===originalInputs[0]&&originalInputs[0].selectionStart===7&&originalInputs[0].selectionEnd===14;")
    keys('key', 'Escape')
    check('Escape from writing exposes keyboard-visible margin control', "return document.activeElement.className==='marker'&&getComputedStyle(document.activeElement).outlineWidth==='2px';")
    keys('key', 'Return')
    check('Margin control is an Enter-operable pointer/keyboard route', "return document.querySelector('#actions').matches(':popover-open');")
    keys('key', 'Escape')
    evaluate("document.querySelectorAll('.writing')[2].focus();document.querySelectorAll('.writing')[2].setSelectionRange(75,75);document.querySelectorAll('.marker')[2].click();return true;")
    check('Page links disclosed from paragraph without a standing reference region', "return document.querySelector('#link-actions button').textContent.includes('[[Small observations]]');")
    evaluate("document.querySelector('#link-actions button').click();return true;")
    check('Following page link opens editable synthetic page', "return document.querySelector('#page-title').textContent==='Small observations'&&document.activeElement.className==='writing';")
    evaluate("document.querySelector('#nav-toggle').click();document.querySelector('#page-list button').click();return true;")
    check('Navigation back retains exact journal draft', "return document.querySelector('.writing').value===draft;")
    evaluate("const input=document.querySelectorAll('.writing')[2];input.focus();input.setSelectionRange(input.value.indexOf('[[')+3,input.value.indexOf('[[')+3);return true;")
    keys('key', 'ctrl+Return')
    check('Ctrl+Enter at page-link caret follows seeded page', "return document.querySelector('#page-title').textContent==='Small observations';")
    evaluate("document.querySelector('#nav-toggle').click();document.querySelector('#page-list button').click();document.querySelector('.task-marker input').click();return true;")
    check('Task completion stays secondary and session-local', "return document.querySelector('.task-marker input').checked&&document.querySelectorAll('.row')[4].classList.contains('done');")
    evaluate("document.querySelectorAll('.marker')[1].click();document.querySelector('#task-action').click();return true;")
    check('Intentional contextual conversion keeps text and returns to writing', "return document.querySelectorAll('.task-marker input').length===2&&document.activeElement===document.querySelectorAll('.writing')[1];")
    evaluate("document.querySelectorAll('.marker')[1].click();document.querySelector('#task-action').click();document.querySelector('#preview-toggle').click();return true;")
    control('#language', 'fa')
    check('Persian UI does not switch Gregorian calendar', "return document.documentElement.dir==='rtl'&&document.querySelector('#calendar').value==='gregory';")
    control('#calendar', 'persian')
    control('#language', 'en')
    check('English UI can independently display Jalali', "return document.documentElement.dir==='ltr'&&document.querySelector('#calendar').value==='persian'&&document.querySelector('#page-title').textContent.includes('1405');")
    control('#language', 'fa')
    control('#theme', 'dark')
    keys('key', 'Escape')
    window.resize(390, 844)
    pump(.3)
    evaluate("document.querySelectorAll('.writing')[3].focus();document.querySelectorAll('.writing')[3].setSelectionRange(16,16);window.narrowInputs=[...document.querySelectorAll('.writing')];return true;")
    check('Narrow RTL has no document/paragraph overflow or clipped text', "return document.documentElement.scrollWidth<=innerWidth&&[...document.querySelectorAll('.writing')].every(el=>el.scrollWidth<=el.clientWidth+1&&el.scrollHeight<=el.clientHeight+1);")
    check('RTL structural indentation follows shared edge, independent text direction', "const rows=[...document.querySelectorAll('.row')];return rows[2].getBoundingClientRect().right<rows[1].getBoundingClientRect().right&&rows[3].getBoundingClientRect().right<rows[2].getBoundingClientRect().right&&document.querySelectorAll('.writing')[3].dir==='auto';")
    check('Content direction is independent of Persian UI; English is LTR, Persian is RTL', "return document.documentElement.dir==='rtl'&&getComputedStyle(narrowInputs[0]).direction==='ltr'&&getComputedStyle(narrowInputs[3]).direction==='rtl'&&narrowInputs.every(el=>el.dir==='auto'&&getComputedStyle(el).textAlign==='start');")
    check('Shell/theme/language changes preserve drafts and completion', "return document.querySelector('.writing').value===draft&&document.querySelector('.task-marker input').checked;")
    shot('03-narrow-fa-dark-editing')
    evaluate("window.rtlText=narrowInputs[3].value;narrowInputs[3].setSelectionRange(16,16);return true;")
    keys('key', 'Left')
    check('Native RTL cursor moves without rewriting text', "return document.activeElement===narrowInputs[3]&&narrowInputs[3].selectionStart!==16&&narrowInputs[3].value===rtlText;")
    keys('key', 'Right')
    check('Opposite cursor move returns to original RTL caret', "return narrowInputs[3].selectionStart===16&&narrowInputs[3].value===rtlText;")
    keys('key', 'shift+Left')
    check('Native shift selection works in Persian/mixed text', "return narrowInputs[3].selectionStart!==narrowInputs[3].selectionEnd&&narrowInputs[3].value===rtlText;")
    evaluate("narrowInputs[3].setSelectionRange(16,16);window.narrowGeometry=narrowInputs.map(el=>{const r=el.getBoundingClientRect();return [r.x,r.y,r.width,r.height,el.scrollHeight]});return true;")
    keys('key', 'ctrl+period')
    check('Narrow contextual sheet stays inside viewport', "const r=document.querySelector('#actions').getBoundingClientRect();return r.left>=0&&r.right<=innerWidth&&r.top>=0&&r.bottom<=innerHeight;")
    check('Narrow menu is compact and leaves text geometry unchanged', "return document.querySelector('#actions').offsetHeight<130&&narrowInputs.every((el,i)=>{const r=el.getBoundingClientRect();return JSON.stringify([r.x,r.y,r.width,r.height,el.scrollHeight])===JSON.stringify(narrowGeometry[i]);});")
    keys('key', 'Escape')
    check('Narrow contextual dismissal preserves caret', "return document.activeElement===narrowInputs[3]&&document.activeElement.selectionStart===16;")
    check('Composition guard does not intercept contextual shortcut', "const el=document.activeElement;el.dispatchEvent(new CompositionEvent('compositionstart',{bubbles:true}));el.dispatchEvent(new KeyboardEvent('keydown',{key:'.',ctrlKey:true,bubbles:true}));const kept=!document.querySelector('#actions').matches(':popover-open')&&document.activeElement===el;el.dispatchEvent(new CompositionEvent('compositionend',{bubbles:true}));return kept;")
    evaluate("narrowInputs[3].focus();narrowInputs[3].setSelectionRange(narrowInputs[3].value.length,narrowInputs[3].value.length);return true;")
    addition = 'Draft addition: keep the native text and compare before deciding. A second thought stays in the draft, never silently replacing the saved sample.'
    ending = 'Pending is not saved. Failed is not lost. Uncertainty needs an explicit decision.'
    keys('key', 'Return')
    wait_for("return narrowInputs[3].value===rtlText+'\\n';")
    keys('type', '--clearmodifiers', '--delay', '8', addition)
    wait_for('return narrowInputs[3].value===rtlText+"\\n"+' + json.dumps(addition) + ';')
    keys('key', 'Return')
    keys('type', '--clearmodifiers', '--delay', '8', ending)
    expected = '\n' + addition + '\n' + ending
    wait_for('return narrowInputs[3].value===rtlText+' + json.dumps(expected) + ';')
    check('Long mixed-script draft receives every native keystroke before review', 'return narrowInputs[3].value===rtlText+' + json.dumps(expected) + ';')
    evaluate("window.recoveryDraft=narrowInputs[3].value;return true;")
    evaluate("document.querySelector('#preview-toggle').click();return true;")
    for state in ('pending', 'failed', 'uncertain', 'recovery'):
        control('#simulation', state)
        keys('key', 'Escape')
        check(state + ': explicit persistent feedback and actionable review', "return !document.querySelector('#safety').hidden&&document.querySelector('#safety').innerText.length>60&&document.querySelector('#safety button')&&document.querySelector('#save-state').classList.contains('problem')&&document.querySelector('.writing').value===draft;")
        evaluate("document.querySelector('#safety button').click();return true;")
        check(state + ': review does not discard text', "return document.querySelector('#trust').open&&document.querySelector('.writing').value===draft;")
        if state == 'recovery':
            check('Recovery comparison uses explicit read-only samples; never silently applies', "return !document.querySelector('#comparison').hidden&&document.querySelector('#older').readOnly&&document.querySelector('#current').readOnly&&document.querySelector('#keep-current')&&document.querySelector('.writing').value===draft;")
            check('Recovery compares the same paragraph baseline against the actual draft', "const older=document.querySelector('#older').value,current=document.querySelector('#current').value;return older===rtlText&&current===recoveryDraft&&older!==recoveryDraft ? true : {older,current,expectedOld:rtlText,expectedDraft:recoveryDraft};")
            check('Recovery dialog is visible and fits the narrow viewport', "const el=document.querySelector('#trust'),r=el.getBoundingClientRect();return r.top>=0&&r.left>=0&&r.right<=innerWidth&&r.bottom<=innerHeight&&document.elementFromPoint(r.left+r.width/2,r.top+30)?.closest('dialog')===el ? true : {rect:[r.x,r.y,r.width,r.height],viewport:[innerWidth,innerHeight]};")
            check('Comparison wraps horizontally and scrolls long draft vertically', "const inputs=[document.querySelector('#older'),document.querySelector('#current')];const current=inputs[1];const wrap=inputs.every(el=>el.scrollWidth<=el.clientWidth+1);current.scrollTop=current.scrollHeight;const end=current.scrollTop>0&&current.scrollTop+current.clientHeight>=current.scrollHeight-1;current.scrollTop=0;return wrap&&end;")
            check('Safe keep-current action stays visible outside comparison scroll area', "const b=document.querySelector('#keep-current'),r=b.getBoundingClientRect();return r.top>=0&&r.bottom<=innerHeight&&document.elementFromPoint(r.left+r.width/2,r.top+r.height/2)===b;")
            shot('06-recovery-comparison')
        keys('key', 'Escape')
        check(state + ': dismissing details cannot hide unresolved state', "return !document.querySelector('#safety').hidden;")
        evaluate("document.querySelector('#preview-toggle').click();return true;")
    keys('key', 'Escape')
    evaluate("document.querySelector('#safety button').click();document.querySelector('#keep-current').click();return true;")
    check('Explicit simulated resolution retains draft and leaves honest session-only status', "return document.querySelector('#safety').hidden&&document.querySelector('.writing').value===draft&&document.querySelector('#save-state').textContent.includes('نشست');")
    check('Resolved warning returns focus to writing, not a removed review button', "return document.activeElement.className==='writing';")
    evaluate("document.querySelector('#nav-toggle').click();[...document.querySelectorAll('#page-list button')].find(el=>el.textContent==='Dense outline').click();return true;")
    check('Dense outline has 29 technical blocks, three levels and two tasks', "return document.querySelectorAll('.writing').length===29&&[0,1,2].every(d=>document.querySelector(`[data-depth='${d}']`))&&document.querySelectorAll('.task-marker input').length===2;")
    check('Dense narrow RTL has no overflow or clipped paragraph content', "return document.documentElement.scrollWidth<=innerWidth&&[...document.querySelectorAll('.writing')].every(el=>el.scrollWidth<=el.clientWidth+1&&el.scrollHeight<=el.clientHeight+1);")
    window.resize(1300,900)
    pump(.3)
    evaluate("document.querySelector('#preview-toggle').click();return true;")
    control('#language','en')
    control('#theme','light')
    keys('key','Escape')
    evaluate("scrollTo(0,0);document.activeElement.blur();window.denseInputs=[...document.querySelectorAll('.writing')];window.denseGeometry=denseInputs.map(el=>{const r=el.getBoundingClientRect();return [r.x,r.y,r.width,r.height,el.scrollHeight]});return true;")
    shot('07-dense-outline')
    check('Dense rhythm uses 26.4px text lines and 3px inter-block margins', "const s=getComputedStyle(denseInputs[0]),r=getComputedStyle(denseInputs[0].closest('.row'));return Math.abs(parseFloat(s.lineHeight)-26.4)<.01&&r.marginBottom==='3px'&&r.marginTop==='3px';")
    check('Task checkbox and dot share first-line alignment without extra row height', "const row=document.querySelector('.task-marker:has(input)').closest('.row'),text=row.querySelector('.writing').getBoundingClientRect(),box=row.querySelector('input').getBoundingClientRect();return row.offsetHeight<=Math.max(32,text.height)&&Math.abs((box.top+box.height/2)-(text.top+2+26.4/2))<2;")
    evaluate("denseInputs[0].focus();return true;")
    check('Dense rest/edit geometry remains exact across the whole outline', "return denseInputs.every((el,i)=>{const r=el.getBoundingClientRect();return JSON.stringify([r.x,r.y,r.width,r.height,el.scrollHeight])===JSON.stringify(denseGeometry[i]);});")
    check('Authored Unicode isolates preserve embedded English code and punctuation', "return denseInputs[4].value.includes('\u2066parseInput()\u2069')&&denseInputs[14].value.includes('\u2066(status: pending)\u2069')&&getComputedStyle(denseInputs[4]).direction==='rtl';")
    evaluate("denseInputs[28].scrollIntoView({block:'end'});denseInputs[28].focus();denseInputs[28].setSelectionRange(4,9,'backward');return true;")
    keys('key','ctrl+period')
    check('Menu clamps to viewport near bottom of a long outline', "const r=document.querySelector('#actions').getBoundingClientRect();return r.top>=12&&r.bottom<=innerHeight-12&&r.left>=12&&r.right<=innerWidth-12;")
    keys('key','Escape')
    check('Bottom-of-outline dismissal returns backward caret selection without jumping to top', "return document.activeElement===denseInputs[28]&&denseInputs[28].selectionStart===4&&denseInputs[28].selectionEnd===9&&scrollY>300;")
    window.resize(320,700)
    pump(.3)
    check('Dense content wraps without horizontal overflow at 320px', "const clipped=[...document.querySelectorAll('.writing')].map((el,i)=>({i,width:[el.scrollWidth,el.clientWidth],height:[el.scrollHeight,el.clientHeight]})).filter(el=>el.width[0]>el.width[1]+1||el.height[0]>el.height[1]+1);return document.documentElement.scrollWidth<=innerWidth&&!clipped.length ? true : {viewport:innerWidth,doc:document.documentElement.scrollWidth,clipped};")
    evaluate("denseInputs[0].scrollIntoView({block:'center'});denseInputs[0].focus();return true;")
    keys('key','ctrl+period')
    click('.writing')
    check('Outside pointer dismissal leaves focus at clicked text, not at menu item', "return !document.querySelector('#actions').matches(':popover-open')&&document.activeElement===denseInputs[0];")
    check('No runtime, rejected promise or CSP errors', 'return fixtureErrors.length===0 ? true : fixtureErrors;')
    manifest = {'label': 'Standalone synthetic prototype, not compiled production or native Fedora acceptance',
                'checks_passed': checks, 'screenshots': screenshots,
                'source_sha256': {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in [ROOT/'index.html', ROOT/'styles.css', ROOT/'preview.js']},
                'webkit': '.'.join(str(n) for n in [WebKit2.get_major_version(), WebKit2.get_minor_version(), WebKit2.get_micro_version()]),
                'input': 'Existing xdotool XTest key/type; DOM focus/click for setup and selected assertions. Not IME or screen-reader testing.'}
    (OUT/'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2)+'\n')
    print(f'{len(checks)} checks passed. Evidence: {OUT}')
finally:
    window.destroy()
    pump()
