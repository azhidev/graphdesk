// Actual compiled App + CSS, synthetic IPC only. No graph, filesystem or native acceptance.
import { mount, tick } from 'svelte';
import { mockIPC, mockWindows } from '@tauri-apps/api/mocks';
import App from '../../src/App.svelte';
import '../../src/foundation.css';

const params = new URLSearchParams(location.search);
const language = params.get('lang') === 'fa' ? 'fa' : 'en';
const initial = { language, theme: params.get('theme') === 'dark' ? 'dark' : 'light', calendar: language === 'fa' ? 'jalali' : 'gregorian', search_mode: 'original', habit_timezone: null };
const entry = { path: '/synthetic-studio.sqlite3', graph_id: 'studio' };
const page = { id: 'journal', title: '2026-11-11', journal_date: '2026-11-11' };
const other = { id: 'atlas', title: 'Project Atlas', journal_date: null };
const registry = { remember: true, reopen: true, entries: [entry], warning: false };
const blocks = [
  ['A quieter start. برای کارهای مهم جا باز کنیم.', null],
  ['Project Atlas — a small, deliberate next step.', null],
  ['Review the navigation hierarchy before adding detail.', 'b1'],
  ['یادداشت فارسی: تمرکز بر خوانایی، نه تزئین.', 'b1'],
  ['English inside فارسی — preserve the shared outline edge.', 'b3'],
  ['یادداشت امروز با واژهٔ GraphDesk و عدد ۱۲۳.\nA little more room to think.', 'b1'],
  ['Read a few pages, then capture one useful idea.', null],
].map(([content, parent_id], position) => ({ id: `b${position}`, page_id: page.id, parent_id, position, content, task_status: null }));
const now = Math.floor(Date.now() / 1000);
const habits = ['Read a few pages', 'Weekly review · مرور هفتگی', 'کاهش مرور شبانه · Less scrolling'].map((name,i) => ({
  id: `habit-${i}`, revision: 1, definition: { name, kind: i === 2 ? 'negative' : 'positive', archived: false,
    schedule: i === 2 ? null : { anchor: now + (i === 0 ? -1800 : 86400), timezone: 'Asia/Tehran', every: 1, unit: i === 0 ? 'days' : 'weeks', mode: 'fixed' } },
}));
let rejectSave;
// Follow-up interaction fixture controls; in-memory only, never native IPC.
const fixture = window.polishIPC = { calls: [], holdTime: false, holdMutation: false, failMutation: false, releaseTime: null, releaseMutation: null, habits, hiddenRows: [] };
const events = [{ id:'synthetic-voided',habit_id:'habit-0',kind:'completion',occurred_at:now-900,recorded_at:now-899,period_start:null,period_end:null,revision:2,voided:true }];
mockWindows('main'); window.isTauri = true;
mockIPC((cmd,args) => {
  switch(cmd) {
    case 'preferences_load': return { preferences: initial, warning: false };
    case 'preferences_save': case 'graph_registry_record': case 'recovery_put': case 'recovery_clear': return cmd === 'graph_registry_record' ? registry : null;
    case 'graph_first_run': return { fresh: true, demo: entry, registry, warning: false };
    case 'graph_prepare': return { ...entry, ticket: 'studio' };
    case 'graph_activate': return { ...entry, token: 'session', pages: [page,other] };
    case 'recovery_inventory': return 0;
    case 'recovery_list': case 'recovery_notes': return [];
    case 'editor_journal': case 'editor_find_journal': return page;
    case 'editor_page': return { blocks: args.pageId === page.id ? blocks : [{ ...blocks[0], id:'atlas-block', page_id:other.id }], can_undo:false, can_redo:false };
    case 'editor_links': return { references:[], backlinks:[] };
    case 'editor_search': return [{ id:'b1',page_id:page.id,kind:'block',text:blocks[1].content }];
    case 'editor_tasks': return [{ id:'b2',page_id:page.id,page_title:page.title,content:blocks[2].content,task_status:'todo' }];
    case 'editor_apply': return new Promise((_,reject) => { rejectSave=reject; });
    case 'extension_state': return { graph_id:'studio', extensions:[{id:'graphdesk.habits',enabled:true}] };
    case 'habits_timezone': return { system:'Asia/Tehran',resolved:'Asia/Tehran' };
    case 'habits_request': {
      const r=args.request;
      fixture.calls.push(structuredClone(r));
      if(r.op==='list') return {type:'habits',data:habits.slice(0,r.limit)};
      if(r.op==='active_reminders'||r.op==='native_reminders') return {type:r.op,data:{active_count:1,next_transition:null,after:null,exhausted:true,...(r.op==='native_reminders'?{has_opportunities:false}:{})}};
      if(r.op==='query') {
        const matching=habits.filter((h,i)=>!fixture.hiddenRows.includes(h.id)&&h.definition.archived===(r.filter==='archived')&&(r.filter!=='due'||i!==1));
        return {type:'page',data:{habits:matching,statuses:matching.map(h=>({habit_id:h.id,negative:null,positive:h.definition.schedule ? {due:h.id==='habit-0',occurrence:h.definition.schedule.anchor,next_occurrence:now+86400}:null})),after:null,exhausted:true,examined:3}};
      }
      if(r.op==='time') {
        const convert=()=>{
        const instant=r.input.kind==='instant'?r.input.instant:Date.parse(r.input.local+(r.timezone==='Asia/Tehran'?'+03:30':'Z'))/1000;
        const parts=new Intl.DateTimeFormat('en-CA',{timeZone:r.timezone,year:'numeric',month:'2-digit',day:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit',hourCycle:'h23'}).formatToParts(instant*1000);
        const p=key=>parts.find(part=>part.type===key).value;
        return {type:'time',data:{instant,timezone:r.timezone,local:`${p('year')}-${p('month')}-${p('day')}T${p('hour')}:${p('minute')}:${p('second')}`,resolution:'exact'}};
        };
        if(fixture.holdTime) return new Promise(resolve=>fixture.releaseTime=()=>resolve(convert()));
        return convert();
      }
      if(r.op==='events') return {type:'events',data:events.filter(e=>e.habit_id===r.habit_id)};
      if(r.op==='get') return {type:'habit',data:habits.find(h=>h.id===r.id)};
      const mutate=()=>{
        if(fixture.failMutation) throw Error('Synthetic acknowledgement lost');
        if(r.op==='record') { let e=events.find(e=>e.id===r.input.id);if(!e){e={...r.input,revision:1,voided:false,recorded_at:now};events.push(e);}return {type:'event',data:e}; }
        if(r.op==='create') {let h=habits.find(h=>h.id===r.input.id);if(!h){h={...r.input,revision:1};habits.push(h);}return {type:'habit',data:h};}
        if(r.op==='update') {const h=habits.find(h=>h.id===r.id);if(h.revision!==r.expected_revision)throw Error('revision conflict');h.definition=r.definition;h.revision++;return {type:'habit',data:h};}
        if(r.op==='correct') {const e=events.find(e=>e.id===r.event_id);if(e.revision!==r.expected_revision)throw Error('revision conflict');e.voided=r.voided;e.revision++;return {type:'event',data:e};}
        throw Error('Unsupported synthetic operation: '+r.op);
      };
      if(fixture.holdMutation) return new Promise((resolve,reject)=>fixture.releaseMutation=()=>{try{resolve(mutate())}catch(e){reject(e)}});
      return mutate();
    }
    default: throw Error('Unexpected synthetic command: '+cmd);
  }
}, { shouldMockEvents: true });
const checks=[];
function assert(condition,label) { if(!condition) throw Error(label); checks.push(label); }
const sleep=ms=>new Promise(resolve=>setTimeout(resolve,ms));
async function until(predicate) { for(let n=0;n<100;n++){await tick();if(predicate())return;await sleep(30);} throw Error('Fixture wait timed out'); }
const button=(text,root=document)=>[...root.querySelectorAll('button')].find(el=>el.textContent.trim()===text);
const click=async text=>{const el=button(text);if(!el)throw Error('Missing button: '+text);el.click();await tick();await sleep(60);};
const overflow=el=>el.scrollWidth<=el.clientWidth+1;
const box=el=>{const r=el.getBoundingClientRect();return {left:r.left,width:r.width,top:r.top};};
const getFrame=()=>box(document.querySelector('.workspace-page'));

window.polish={checks};
try {
  mount(App,{target:document.body});
  await until(()=>document.querySelectorAll('.block-row').length===7 && document.querySelector('.extension-nav button'));
  assert(document.querySelector('.header-status').textContent.includes(language==='fa'?'ویرایشگر:':'Editor:'),'header save status is explicitly editor-owned');
  const journal=getFrame();
  const block=document.querySelector('[data-block-id="b5"] .block-content');block.click();await tick();
  const textarea=document.querySelector('textarea[aria-label]');textarea.focus();
  assert(textarea.dir==='auto'&&textarea.value.includes('GraphDesk'),'native mixed-script textarea retained');
  assert(getComputedStyle(textarea.closest('.block-row'),'::before').width==='2px','restrained editor focus mark remains visible without a row panel');
  assert(getComputedStyle(document.querySelector('.primary-nav button:not([aria-current])')).opacity==='1','enabled navigation is not dimmed');
  assert(getComputedStyle(document.querySelector('#editor-toolbar button:disabled')).opacity==='0.55','intrinsically unavailable undo stays disabled');
  window.polish.habits=async()=>{
    document.querySelector('.extension-nav button').click();await until(()=>document.querySelector('.habits'));
    await click(language==='fa'?'همهٔ فعال‌ها':'All active');await until(()=>document.querySelectorAll('.habits li').length===3);
    const current=getFrame();assert(current.width>=journal.width&&Math.abs((current.left+current.width/2)-(journal.left+journal.width/2))<1,'Habits retains its frame while narrower WRITE-P1 Notes stays centered');
    assert(document.querySelector('.header-status').textContent.includes(language==='fa'?'ویرایشگر:':'Editor:'),'editor status remains scoped in Habits');
    const filter=document.querySelector('.filters [aria-pressed=true]');filter.focus();
    assert(getComputedStyle(filter).outlineWidth==='2px','selected filter retains separate keyboard focus');
    assert(getComputedStyle(filter).backgroundColor!==getComputedStyle(document.querySelector('.filters button[aria-pressed=false]')).backgroundColor,'selection differs from ordinary quiet controls');
    assert(overflow(document.querySelector('.content'))&&overflow(document.querySelector('.habits')),'Habits has no horizontal overflow');
  };
  window.polish.tasks=async()=>{await click(language==='fa'?'کارها':'Tasks');await until(()=>document.querySelector('.task-result'));const current=getFrame();assert(current.width>=journal.width&&Math.abs((current.left+current.width/2)-(journal.left+journal.width/2))<1,'Tasks retains its frame while narrower Notes stays centered');assert(overflow(document.querySelector('.tasks-workspace')),'Tasks filter layout fits');};
  window.polish.settings=async()=>{await click(language==='fa'?'تنظیمات':'Settings');await until(()=>document.querySelector('.settings-dialog').open);assert(overflow(document.querySelector('.settings-dialog')),'Settings controls fit dialog');};
  window.polish.closeSettings=()=>document.querySelector('.settings-header button').click();
  window.polish.search=async()=>{document.querySelector('#search-entry').click();await tick();const input=document.querySelector('.search-field input');input.value='Atlas';input.dispatchEvent(new Event('input',{bubbles:true}));await until(()=>document.querySelector('.results button'));assert(overflow(document.querySelector('.search-sidebar')),'Search input/results fit sidebar');};
  window.polish.form=async()=>{await click(language==='fa'?'عادت جدید':'New habit');await until(()=>document.querySelector('.habits + dialog')?.open || [...document.querySelectorAll('dialog')].some(d=>d.open&&d.querySelector('.timestamp .preview')));await until(()=>document.querySelector('.timestamp .preview'));const dialog=[...document.querySelectorAll('dialog')].find(d=>d.open);assert(overflow(dialog)&&overflow(dialog.querySelector('.timestamp')),'unchanged timestamp form fits dialog');assert(dialog.querySelector('.date-fields').dir==='ltr','timestamp field order/direction unchanged');};
  window.polish.statusFailure=async()=>{
    const field=document.querySelector('textarea[aria-label]');field.value+=' · synthetic edit';field.dispatchEvent(new Event('input',{bubbles:true}));
    await until(()=>rejectSave);assert(document.querySelector('.header-status').textContent.includes(language==='fa'?'در حال ذخیره':'Saving'),'pending editor status is not hidden');
    rejectSave(Error('synthetic save failure'));await until(()=>document.querySelector('.header-status.problem'));
    assert(document.querySelector('.header-status').textContent.includes(language==='fa'?'خطا':'Error'),'failed editor save remains explicit');
    assert(document.querySelector('#editor-toolbar .problem'),'editor error/recovery toolbar remains present');
    assert(document.querySelector('textarea[aria-label]')===field,'status changes never remount active textarea');
  };
  window.polish.ready=true;
} catch(error) {window.polish.error=String(error);}
