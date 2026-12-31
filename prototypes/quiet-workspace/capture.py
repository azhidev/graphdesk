"""Synthetic HTML preview only: existing WebKitGTK/Xvfb, no app or graphs.

Run from the repository root:
  xvfb-run -a -s '-screen 0 1600x1400x24 -nolisten tcp' /usr/bin/python3 prototypes/quiet-workspace/capture.py
Writes screenshots and a check report only inside this prototype directory.
"""
import json
import hashlib
import shutil
import time
from pathlib import Path

import gi
gi.require_version('Gtk', '3.0')
gi.require_version('Gdk', '3.0')
gi.require_version('WebKit2', '4.1')
from gi.repository import Gdk, Gtk, WebKit2

ROOT = Path(__file__).resolve().parent
if shutil.disk_usage(ROOT).free < 256 * 1024 * 1024:
    raise RuntimeError('Less than 256 MiB guest space available; no rendering or cleanup attempted.')
EARLIER = {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in (ROOT / 'screenshots').glob('*.png')}
OUT = ROOT / 'screenshots' / 'revision-02'
OUT.mkdir(exist_ok=True)
results = []


def pump(seconds=.12):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        while Gtk.events_pending():
            Gtk.main_iteration_do(False)
        time.sleep(.01)


def evaluate(web, code):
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
        raise RuntimeError(result.get('error', 'JavaScript evaluation timed out'))
    return result['value']


def load(query, width=1300, height=1000):
    window = Gtk.Window()
    window.set_default_size(width, height)
    web = WebKit2.WebView.new_with_context(WebKit2.WebContext.new_ephemeral())
    manager = web.get_user_content_manager()
    manager.add_script(WebKit2.UserScript.new(
        'window.fixtureErrors=[];addEventListener("error",e=>fixtureErrors.push(e.message));'
        'addEventListener("unhandledrejection",e=>fixtureErrors.push(String(e.reason)));'
        'addEventListener("securitypolicyviolation",e=>fixtureErrors.push("CSP: "+e.violatedDirective));',
        WebKit2.UserContentInjectedFrames.TOP_FRAME, WebKit2.UserScriptInjectionTime.START, None, None))
    # Ephemeral WebKit context: the preview itself has no persistence APIs.
    window.add(web)
    done = []
    web.connect('load-changed', lambda _, event: done.append(True) if event == WebKit2.LoadEvent.FINISHED else None)
    window.show_all()
    window.move(0, 0)
    web.grab_focus()
    web.load_uri((ROOT / 'index.html').as_uri() + '?' + query)
    end = time.monotonic() + 12
    while not done and time.monotonic() < end:
        pump(.02)
    if not done:
        raise RuntimeError('Preview load timeout: ' + query)
    window.get_window().focus(Gdk.CURRENT_TIME)
    web.grab_focus()
    pump(.25)
    return window, web


def check(web, name, script):
    value = evaluate(web, script)
    if value is not True:
        raise AssertionError(f'{name}: {value!r}')
    results.append(name)
    print('PASS:', name)


window, web = load('view=habits')
for appearance in ('light', 'dark'):
    check(web, appearance + ': enabled, selected and disabled controls remain distinct', "document.documentElement.dataset.theme='" + appearance + "';let enabled=getComputedStyle(document.querySelector('#nav-toggle')),disabled=getComputedStyle(document.querySelector('.sidebar button:disabled')),selected=getComputedStyle(document.querySelector('[data-filter=all]'));return enabled.opacity==='1'&&disabled.opacity==='0.55'&&selected.opacity==='1'&&selected.backgroundColor!=='rgba(0, 0, 0, 0)'&&enabled.color===getComputedStyle(document.body).color;")
    check(web, appearance + ': keyboard focus is separate from selection', "let selected=document.querySelector('[data-filter=all]'),before=getComputedStyle(selected).backgroundColor;selected.focus();return getComputedStyle(selected).outlineWidth==='2px'&&getComputedStyle(selected).backgroundColor===before;")
evaluate(web, "document.documentElement.dataset.theme='light';return true;")
check(web, 'Three semantic habit examples; scoped editor status', "return document.querySelectorAll('.habit').length===3 && document.querySelector('.save').textContent.includes('Editor:') && document.querySelector('.habit:last-child').textContent.includes('unknown, not success');")
check(web, 'Direct completion adds no surface or event', "document.querySelector('[data-complete]').click();return !document.querySelector('#side-panel') && document.querySelector('#floating').hidden && document.querySelector('#toast').textContent.includes('no event saved');")
check(web, 'Keyboard-openable menu and initial focus', "document.querySelector('#menu-0').focus();document.querySelector('#menu-0').click();return document.querySelector('#floating').getAttribute('role')==='menu' && document.activeElement.getAttribute('role')==='menuitem';")
check(web, 'Menu arrow navigation, End, Escape and focus return', "document.dispatchEvent(new KeyboardEvent('keydown',{key:'End',bubbles:true}));let last=document.activeElement===document.querySelector('#floating [role=menuitem]:last-child');document.dispatchEvent(new KeyboardEvent('keydown',{key:'ArrowDown',bubbles:true}));let first=document.activeElement===document.querySelector('#floating [role=menuitem]');document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}));return last&&first&&document.querySelector('#floating').hidden&&document.activeElement.id==='menu-0';")
check(web, 'Dirty panel Cancel asks, Keep preserves input', "document.querySelector('#new-habit').click();let input=document.querySelector('#demo-form input');input.value='Retained demo';input.dispatchEvent(new Event('input',{bubbles:true}));document.querySelector('[data-action=close-surface]').click();let asked=document.querySelector('#discard').open;document.querySelector('#keep').click();return asked&&!document.querySelector('#discard').open&&input.value==='Retained demo'&&!!document.querySelector('#side-panel');")
check(web, 'Switching detail cannot replace a dirty panel or duplicate surfaces', "document.querySelector('#habit-1').click();let asked=document.querySelector('#discard').open;document.querySelector('#keep').click();return asked&&document.querySelectorAll('#side-panel').length===1&&document.querySelector('#demo-form input').value==='Retained demo';")
check(web, 'Discard explicitly closes and returns focus', "document.querySelector('[data-action=close-surface]').click();document.querySelector('#discard-confirm').click();return !document.querySelector('#side-panel')&&document.activeElement.id==='new-habit';")
check(web, 'Edited timestamp never shows a valid resolved preview', "document.querySelector('#new-habit').click();let input=document.querySelector('[data-time-field]');input.value='27';input.dispatchEvent(new Event('input',{bubbles:true}));return document.querySelector('[type=submit]').disabled&&document.querySelector('#demo-form').dataset.timeInvalid==='true'&&!document.querySelector('.resolved .resolved-local');")
check(web, 'Pending state blocks departure; uncertainty is explicit', "let select=document.querySelector('#outcome');select.value='pending';select.dispatchEvent(new Event('change',{bubbles:true}));document.querySelector('[data-action=close-surface]').click();let pending=!!document.querySelector('#side-panel')&&!document.querySelector('#discard').open;select.value='uncertain';select.dispatchEvent(new Event('change',{bubbles:true}));document.querySelector('[data-action=close-surface]').click();return pending&&!!document.querySelector('#side-panel')&&document.querySelector('.mutation-feedback').textContent.includes('may already be saved');")
check(web, 'Cancelled uncertain reload retains unresolved outcome', "document.querySelector('[data-action=reload-mutation]').click();let asked=document.querySelector('#discard').open;document.querySelector('#keep').click();return asked&&previewDiagnostics().outcome==='uncertain'&&!!document.querySelector('#side-panel');")
check(web, 'Explicit uncertain reload requires discard confirmation', "document.querySelector('[data-action=reload-mutation]').click();let asked=document.querySelector('#discard').open;document.querySelector('#discard-confirm').click();return asked&&!document.querySelector('#side-panel');")
check(web, 'Contextual event entry is an ordinary form, not menu/dialog', "document.querySelector('#event-2').click();return document.querySelector('#floating').getAttribute('role')==='region'&&!!document.querySelector('#floating form')&&!document.querySelector('#floating').querySelector('[role=menuitem]');")
check(web, 'Outside click never silently loses event input', "let input=document.querySelector('#floating input');input.value='Europe/London';input.dispatchEvent(new Event('input',{bubbles:true}));document.querySelector('h1').dispatchEvent(new Event('pointerdown',{bubbles:true,cancelable:true}));let asked=document.querySelector('#discard').open;document.querySelector('#keep').click();return asked&&!document.querySelector('#floating').hidden&&input.value==='Europe/London';")
check(web, 'Popover Escape uses same discard guard', "document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}));let asked=document.querySelector('#discard').open;document.querySelector('#discard-confirm').click();return asked&&document.querySelector('#floating').hidden&&document.activeElement.id==='event-2';")
check(web, 'Searching and paused never render terminal emptiness', "let select=document.querySelector('#list-state');select.value='searching';select.dispatchEvent(new Event('change',{bubbles:true}));let searching=!!document.querySelector('[data-action=stop]')&&!document.querySelector('.empty');document.querySelector('[data-action=stop]').click();let stopped=previewDiagnostics().view==='habits'&&document.querySelector('#list-feedback').textContent.includes('Search stopped');document.querySelector('[data-action=continue]').click();return searching&&stopped&&!!document.querySelector('[data-action=stop]');")
check(web, 'Incomplete search explains remaining habits and offers Continue search', "let select=document.querySelector('#list-state');select.value='paused';select.dispatchEvent(new Event('change',{bubbles:true}));return !document.querySelector('.empty')&&document.querySelector('#list-feedback').textContent.includes('More habits remain to be checked')&&document.querySelector('[data-action=continue]').textContent==='Continue search';")
check(web, 'Exhausted empty has no next-page invitation; error retains rows', "let select=document.querySelector('#list-state');select.value='empty';select.dispatchEvent(new Event('change',{bubbles:true}));let empty=!!document.querySelector('.empty')&&!document.querySelector('.empty').textContent.includes('next page');select=document.querySelector('#list-state');select.value='error';select.dispatchEvent(new Event('change',{bubbles:true}));return empty&&!document.querySelector('.empty')&&document.querySelectorAll('.habit').length===3&&!!document.querySelector('[role=alert]');")
check(web, 'Preview runtime and CSP have no reported errors', 'return fixtureErrors.length===0 ? true : fixtureErrors;')
window.destroy()
pump()

window, web = load('view=habits&lang=fa&theme=dark', 420, 1000)
check(web, 'Persian search and active-filter wording remain clear', "let select=document.querySelector('#list-state');select.value='paused';select.dispatchEvent(new Event('change',{bubbles:true}));let copy=document.querySelector('#list-feedback').textContent;let ok=copy.includes('جستجو هنوز کامل نشده')&&document.querySelector('[data-action=continue]').textContent==='ادامهٔ جستجو'&&document.querySelector('[data-filter=all]').textContent==='عادت‌های فعال';select=document.querySelector('#list-state');select.value='ready';select.dispatchEvent(new Event('change',{bubbles:true}));return ok;")
check(web, 'Narrow event entry adapts to panel, not cramped popover', "document.querySelector('#event-2').click();return !!document.querySelector('#side-panel')&&document.querySelector('#floating').hidden&&document.querySelector('.main').inert;")
check(web, 'Narrow form footer remains visible; fields scroll independently', "let footer=document.querySelector('.form-footer').getBoundingClientRect(),body=document.querySelector('.form-body');return footer.top>=0&&footer.bottom<=innerHeight&&body.scrollHeight>body.clientHeight;")
check(web, 'Confirmation preserves three timestamp groups and boundaries', "let kind=document.querySelector('#event-kind');kind.value='confirmation';kind.dispatchEvent(new Event('change',{bubbles:true}));return !document.querySelector('#period-fields').hidden&&document.querySelectorAll('.timestamp').length===3&&document.querySelector('#period-fields').textContent.includes('شامل')&&document.querySelectorAll('.timestamp .calendar-choice').length===3;")
check(web, 'Narrow panel has no horizontal inner overflow', "return [...document.querySelectorAll('.panel,.form-body,fieldset')].every(el=>el.scrollWidth<=el.clientWidth+1);")
window.destroy()
pump()

shots = [
    ('01-journal-en-light', 'view=journal', 1300, 1000),
    ('02-habits-en-light', 'view=habits', 1300, 1000),
    ('03-journal-fa-dark-narrow', 'view=journal&lang=fa&theme=dark&focus=editor', 420, 1000),
    ('04-habits-fa-dark-popover', 'view=habits&lang=fa&theme=dark&popover=actions', 420, 1000),
    ('05-habit-panel-fa-jalali', 'view=habits&lang=fa&panel=habit', 1300, 1200),
    ('06-history-voided', 'view=habits&panel=history', 1300, 1000),
    ('07-state-sheet', 'view=states', 1300, 1000),
    ('08-habit-panel-fa-jalali-narrow', 'view=habits&lang=fa&panel=habit', 420, 1200),
]
manifest = []
for name, query, width, height in shots:
    window, web = load(query, width, height)
    check(web, name + ': no horizontal document overflow', 'return !previewDiagnostics().overflow;')
    check(web, name + ': no horizontal inner overflow', "return [...document.querySelectorAll('.main,.panel,.form-body,fieldset')].every(el=>el.scrollWidth<=el.clientWidth+1);")
    check(web, name + ': no runtime/CSP errors', 'return fixtureErrors.length===0 ? true : fixtureErrors;')
    if 'focus=editor' in query:
        check(web, 'Editor keyboard-focus specimen uses the real focus-within outline', "document.querySelector('#demo-editor').focus();let row=document.querySelector('.block.selected');return row.matches(':focus-within')&&getComputedStyle(row).outlineWidth==='2px';")
    if 'view=journal' in query:
        check(web, name + ': supporting chrome is compact without compressing blocks', "let first=document.querySelector('.block'),heading=document.querySelector('h1'),gap=first.getBoundingClientRect().top-heading.getBoundingClientRect().bottom,line=parseFloat(getComputedStyle(document.querySelector('.outline')).lineHeight);return gap<130&&getComputedStyle(first).paddingTop==='5px'&&Math.abs(line-26.88)<.01 ? true : {gap,line,padding:getComputedStyle(first).paddingTop};")
    if 'popover' in query:
        check(web, 'RTL popover stays inside viewport', "let r=document.querySelector('#floating').getBoundingClientRect();return r.left>=11&&r.right<=innerWidth-11&&r.top>=11&&r.bottom<=innerHeight-11;")
        window.resize(width, 700)
        pump(.2)
        check(web, 'Popover handles viewport resize and vertical collision', "let r=document.querySelector('#floating').getBoundingClientRect();return r.left>=11&&r.right<=innerWidth-11&&r.top>=11&&r.bottom<=innerHeight-11;")
        evaluate(web, "document.querySelector('.main').scrollTop=150;return true;")
        pump()
        check(web, 'Popover repositions on scroll', "let r=document.querySelector('#floating').getBoundingClientRect();return r.left>=11&&r.right<=innerWidth-11&&r.top>=11&&r.bottom<=innerHeight-11;")
        evaluate(web, "document.querySelector('.main').scrollTop=0;return true;")
        window.resize(width, height)
        pump()
    if 'panel=habit' in query:
        check(web, 'Desktop form footer stays visible', "let r=document.querySelector('.form-footer').getBoundingClientRect();return r.bottom<=innerHeight&&r.top>=0;")
    if 'panel=history' in query:
        check(web, 'Restore remains an enabled readable action beside a muted voided event', "let button=document.querySelector('.voided button'),style=getComputedStyle(button);return !button.disabled&&style.opacity==='1'&&style.color===getComputedStyle(document.body).color;")
    if name.startswith('08-'):
        check(web, 'Narrow Jalali main fields have usable widths', "return document.querySelector('.calendar-choice').value==='jalali'&&[...document.querySelectorAll('.date-fields input')].every(el=>el.clientWidth>=60)&&document.querySelector('.zone-input').clientWidth>=240;")
        check(web, 'Narrow form body reaches every field without footer occlusion', "let body=document.querySelector('.form-body'),footer=document.querySelector('.form-footer');body.querySelectorAll('details').forEach(el=>el.open=true);let fields=[...body.querySelectorAll('input,select,summary')].filter(el=>el.getClientRects().length&&!el.disabled);return fields.every(el=>{el.scrollIntoView({block:'center'});el.focus();let r=el.getBoundingClientRect(),b=body.getBoundingClientRect(),f=footer.getBoundingClientRect();return r.top>=b.top&&r.bottom<=Math.min(b.bottom,f.top);});")
        pump()
        check(web, 'Last focused field and Save/Cancel stay above viewport bottom', "let field=document.activeElement.getBoundingClientRect(),footer=document.querySelector('.form-footer').getBoundingClientRect();return field.bottom<=footer.top&&footer.bottom<=innerHeight&&document.querySelectorAll('.form-footer button').length===2;")
        check(web, 'Final field is reachable at end of body scroll', "let body=document.querySelector('.form-body');body.scrollTop=body.scrollHeight;let r=document.querySelector('#outcome').getBoundingClientRect(),b=body.getBoundingClientRect();return r.top>=b.top&&r.bottom<=b.bottom&&Math.abs(body.scrollHeight-body.clientHeight-body.scrollTop)<2;")
        evaluate(web, "document.querySelectorAll('.form-body details').forEach(el=>el.open=false);document.querySelector('.form-body').scrollTop=0;document.querySelector('#panel-title').focus({preventScroll:true});return true;")
        pump()
    dimensions = evaluate(web, 'return previewDiagnostics();')
    pixbuf = Gdk.pixbuf_get_from_window(window.get_window(), 0, 0, *window.get_size())
    if pixbuf is None:
        raise RuntimeError('Capture failed: ' + name)
    pixbuf.savev(str(OUT / (name + '.png')), 'png', [], [])
    manifest.append({'file': name + '.png', 'query': query, 'viewport': [dimensions['width'], dimensions['height']], 'label': 'Synthetic HTML preview — Ubuntu WebKitGTK/Xvfb, not native Fedora'})
    print('CAPTURE:', name, dimensions['width'], dimensions['height'])
    window.destroy()
    pump()

assert EARLIER == {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in (ROOT / 'screenshots').glob('*.png')}, 'Earlier captures changed'
(OUT / 'manifest.json').write_text(json.dumps({'screenshots': manifest, 'checks_passed': results, 'earlier_capture_sha256': EARLIER}, ensure_ascii=False, indent=2) + '\n')
print(f'{len(results)} preview checks passed. No production or backend tests run.')
